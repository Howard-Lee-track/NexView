#include "local_host_channel.h"
#include <algorithm>
#include <chrono>
#include <iostream>
#include <stdexcept>

using namespace std::chrono_literals;
using Clock = std::chrono::steady_clock;
using nexview::LocalHostChannel;
using Json = nlohmann::json;

void check(bool ok) {
  if (!ok) throw std::runtime_error("channel check failed");
}
template<class F> void until(F condition) {
  auto end = Clock::now() + 12s;
  HANDLE timer = CreateWaitableTimerExW(nullptr, nullptr,
      CREATE_WAITABLE_TIMER_HIGH_RESOLUTION, TIMER_ALL_ACCESS);
  check(timer != nullptr);
  LARGE_INTEGER interval{};
  interval.QuadPart = -1000;  // 100 us without changing system timer resolution.
  while (!condition()) {
    check(Clock::now() < end);
    check(SetWaitableTimer(timer, &interval, 0, nullptr, nullptr, FALSE));
    check(WaitForSingleObject(timer, 1000) == WAIT_OBJECT_0);
  }
  CloseHandle(timer);
}

int main(int argc, char**) {
  auto name = L"\\\\.\\pipe\\NexView.Test." + std::to_wstring(GetCurrentProcessId());
  HANDLE a = CreateNamedPipeW(name.c_str(), PIPE_ACCESS_DUPLEX | FILE_FLAG_OVERLAPPED |
      FILE_FLAG_FIRST_PIPE_INSTANCE, PIPE_TYPE_BYTE | PIPE_REJECT_REMOTE_CLIENTS,
      1, 65536, 65536, 0, nullptr);
  check(a != INVALID_HANDLE_VALUE);
  HANDLE b = CreateFileW(name.c_str(), GENERIC_READ | GENERIC_WRITE, 0, nullptr,
                         OPEN_EXISTING, FILE_FLAG_OVERLAPPED, nullptr);
  check(b != INVALID_HANDLE_VALUE);
  LocalHostChannel left(true), right(false);
  std::thread sender([&]{left.Pump(a);}), receiver([&]{right.Pump(b);});
  until([&]{return left.Connected() && right.Connected();});
  check(left.Receive().at(0)["op"] == "attached");
  check(right.Receive().at(0)["op"] == "attached");
  std::vector<double> samples;
  constexpr int count = 128;
  std::vector<Json> messages;
  for (int i=0; i<count; ++i) {
    std::vector<uint8_t> payload(256, static_cast<uint8_t>(i));
    messages.push_back({{"op","data"},{"id","test-peer"},{"epoch",1},
                        {"stream","control"},{"bytes",Json::binary(payload)}});
  }
  for (int run = 0; run < 6; ++run) {
    auto start = Clock::now();
    for (int i = 0; i < count; ++i)
      check(left.Send(messages[i]));
    int seen = 0;
    until([&]{
      for (auto& v : right.Receive()) check(v == messages.at(seen++));
      return seen == count;
    });
    double ms = std::chrono::duration<double,std::milli>(Clock::now()-start).count();
    if (run) samples.push_back(ms);
    std::cout << "burst_ms " << ms << std::endl;
  }
  std::sort(samples.begin(), samples.end());
  std::cout << "median_ms " << samples[2] << std::endl;
  Json large = {{"chunk",std::string(900000,'v')}};
  check(left.Send(large) && right.Send(large));
  for (auto* side : {&left,&right}) {
    until([&]{
      auto batch = side->Receive();
      if (batch.empty()) return false;
      check(batch.size()==1 && batch[0]==large);
      return true;
    });
  }
  check(!left.Send({{"chunk",std::string(1048576,'v')}}));
  left.Reconnect();
  sender.join();
  CloseHandle(a);
  receiver.join();
  CloseHandle(b);
  check(!left.Connected() && !right.Connected() && !left.Send(large));
  LocalHostChannel limited(false);
  limited.SetConnected(true);
  limited.Receive();
  for (int i=0;i<4096;++i) check(limited.QueueIncoming(Json::object(),1));
  bool bounded = !limited.QueueIncoming(Json::object(),1);
  for (int i=0;i<4096;++i) check(limited.Send(Json::object()));
  bounded &= !limited.Send(Json::object());
  std::cout << "duplex/order/disconnect OK, bounded=" << bounded << std::endl;
  if (argc > 1) return 0;  // Original version is only a reference measurement.
  return bounded && samples[2] < 100 ? 0 : 1;
}
