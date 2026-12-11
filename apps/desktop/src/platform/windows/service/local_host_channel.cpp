#include "local_host_channel.h"

#include <sddl.h>
#include <wtsapi32.h>

#include <array>
#include <algorithm>
#include <cstring>
#include <string>
#include "rd_log.h"

namespace nexview {
namespace {
constexpr size_t kMaxPacket = 1024 * 1024;
constexpr size_t kMaxQueue = 8 * kMaxPacket;
// Tiny CBOR objects can occupy far more memory than their wire size.
constexpr size_t kMaxMessages = 4096;
struct Handle {
  HANDLE value = INVALID_HANDLE_VALUE;
  ~Handle() { if (value && value != INVALID_HANDLE_VALUE) CloseHandle(value); }
};
std::wstring ImagePath(HANDLE process) {
  std::wstring path(32768, L'\0');
  DWORD size = static_cast<DWORD>(path.size());
  if (!QueryFullProcessImageNameW(process, 0, path.data(), &size)) return {};
  path.resize(size);
  return path;
}
std::vector<uint8_t> User(HANDLE token) {
  DWORD size = 0;
  GetTokenInformation(token, TokenUser, nullptr, 0, &size);
  std::vector<uint8_t> result(size);
  if (!size || !GetTokenInformation(token, TokenUser, result.data(), size, &size))
    result.clear();
  return result;
}
}  // namespace

LocalHostChannel::LocalHostChannel(bool server) : server_(server) {
  ProcessIdToSessionId(GetCurrentProcessId(), &session_);
  stop_ = CreateEventW(nullptr, TRUE, FALSE, nullptr);
  wake_ = CreateEventW(nullptr, FALSE, FALSE, nullptr);
  if (stop_ && wake_ && session_) worker_ = std::thread([this] { Run(); });
}
LocalHostChannel::~LocalHostChannel() {
  if (stop_) SetEvent(stop_);
  if (worker_.joinable()) worker_.join();
  if (wake_) CloseHandle(wake_);
  if (stop_) CloseHandle(stop_);
}

bool LocalHostChannel::Authenticate(HANDLE pipe, std::string& reason) const {
  reason = "pipe peer PID unavailable";
  ULONG pid = 0;
  if (!(server_ ? GetNamedPipeClientProcessId(pipe, &pid)
                : GetNamedPipeServerProcessId(pipe, &pid))) return false;
  DWORD session = 0;
  reason = "pipe peer belongs to another session";
  if (!ProcessIdToSessionId(pid, &session) || session != session_) return false;
  Handle process{OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, pid)};
  const auto expected = ImagePath(GetCurrentProcess());
  reason = "pipe peer executable does not match this installation";
  if (!process.value || expected.empty() ||
      _wcsicmp(expected.c_str(), ImagePath(process.value).c_str())) return false;
  Handle token;
  reason = "pipe peer token cannot be queried";
  if (!OpenProcessToken(process.value, TOKEN_QUERY, &token.value)) return false;
  const auto user = User(token.value);
  if (user.empty()) return false;
  const auto sid = reinterpret_cast<const TOKEN_USER*>(user.data())->User.Sid;
  if (!server_) {
    reason = "pipe server is not SYSTEM";
    return IsWellKnownSid(sid, WinLocalSystemSid);
  }
  // A different elevated user must not attach to this console user's files,
  // clipboard, or host controls. The pipe DACL also excludes non-admin callers.
  Handle console_token;
  reason = "console user token unavailable";
  if (!WTSQueryUserToken(session_, &console_token.value)) return false;
  const auto console_user = User(console_token.value);
  reason = "pipe client is not the console user";
  return !console_user.empty() && EqualSid(sid,
      reinterpret_cast<const TOKEN_USER*>(console_user.data())->User.Sid);
}

bool LocalHostChannel::Send(const nlohmann::json& message) {
  if (!connected_) return false;
  auto bytes = nlohmann::json::to_cbor(message);
  if (bytes.empty() || bytes.size() > kMaxPacket) return false;
  const uint32_t size = static_cast<uint32_t>(bytes.size());
  bytes.insert(bytes.begin(), sizeof(size), 0);
  std::memcpy(bytes.data(), &size, sizeof(size));
  std::lock_guard lock(mutex_);
  if (!connected_ || outgoing_.size() >= kMaxMessages ||
      outgoing_bytes_ + bytes.size() > kMaxQueue) return false;
  outgoing_bytes_ += bytes.size();
  const bool notify = outgoing_.empty();
  outgoing_.push_back(std::move(bytes));
  if (notify) SetEvent(wake_);
  return true;
}
void LocalHostChannel::Reconnect() {
  std::lock_guard lock(mutex_);
  connected_ = false;
  SetEvent(wake_);
}
std::vector<nlohmann::json> LocalHostChannel::Receive() {
  std::lock_guard lock(mutex_);
  std::vector<nlohmann::json> result;
  result.swap(incoming_);
  incoming_bytes_ = 0;
  return result;
}
bool LocalHostChannel::QueueIncoming(nlohmann::json message, size_t size) {
  std::lock_guard lock(mutex_);
  if (!connected_ || incoming_.size() >= kMaxMessages ||
      size > kMaxQueue - incoming_bytes_) return false;
  incoming_bytes_ += size;
  incoming_.push_back(std::move(message));
  return true;
}
void LocalHostChannel::SetConnected(bool connected) {
  std::lock_guard lock(mutex_);
  connected_ = connected;
  outgoing_.clear();
  outgoing_bytes_ = 0;
  if (!connected) {
    incoming_.clear();
    incoming_bytes_ = 0;
  }
  incoming_.push_back({{"op", connected ? "attached" : "detached"}});
}

void LocalHostChannel::Run() {
  const auto name = L"\\\\.\\pipe\\NexView.Host." + std::to_wstring(session_);
  std::string last_auth_error;
  while (WaitForSingleObject(stop_, 0) == WAIT_TIMEOUT) {
    Handle pipe;
    if (server_) {
      PSECURITY_DESCRIPTOR descriptor = nullptr;
      if (!ConvertStringSecurityDescriptorToSecurityDescriptorW(
              L"D:P(A;;GA;;;SY)(A;;GA;;;BA)", SDDL_REVISION_1,
              &descriptor, nullptr)) return;
      SECURITY_ATTRIBUTES security{sizeof(security), descriptor, FALSE};
      pipe.value = CreateNamedPipeW(name.c_str(), PIPE_ACCESS_DUPLEX |
          FILE_FLAG_OVERLAPPED | FILE_FLAG_FIRST_PIPE_INSTANCE,
          PIPE_TYPE_BYTE | PIPE_READMODE_BYTE | PIPE_WAIT | PIPE_REJECT_REMOTE_CLIENTS,
          1, 65536, 65536, 0, &security);
      LocalFree(descriptor);
      if (pipe.value != INVALID_HANDLE_VALUE) {
        Handle event{CreateEventW(nullptr, TRUE, FALSE, nullptr)};
        OVERLAPPED connection{};
        connection.hEvent = event.value;
        const BOOL accepted = ConnectNamedPipe(pipe.value, &connection);
        const auto error = accepted ? ERROR_SUCCESS : GetLastError();
        if (error == ERROR_IO_PENDING) {
          HANDLE waits[] = {stop_, event.value};
          if (WaitForMultipleObjects(2, waits, FALSE, INFINITE) != WAIT_OBJECT_0 + 1) {
            CancelIoEx(pipe.value, &connection);
            DWORD unused = 0;
            GetOverlappedResult(pipe.value, &connection, &unused, TRUE);
            return;
          }
        } else if (error != ERROR_SUCCESS && error != ERROR_PIPE_CONNECTED) {
          WaitForSingleObject(stop_, 250);
          continue;
        }
      }
    } else {
      pipe.value = CreateFileW(name.c_str(), GENERIC_READ | GENERIC_WRITE,
          0, nullptr, OPEN_EXISTING, FILE_FLAG_OVERLAPPED |
          SECURITY_SQOS_PRESENT | SECURITY_IDENTIFICATION, nullptr);
    }
    if (pipe.value == INVALID_HANDLE_VALUE) {
      WaitForSingleObject(stop_, 250);
      continue;
    }
    std::string auth_error;
    if (!Authenticate(pipe.value, auth_error)) {
      if (auth_error != last_auth_error)
        LOG_WARN("Local host channel authentication rejected: {}", auth_error);
      last_auth_error = auth_error;
      WaitForSingleObject(stop_, 250);
      continue;
    }
    last_auth_error.clear();
    Pump(pipe.value);
    if (server_) DisconnectNamedPipe(pipe.value);
  }
}

void LocalHostChannel::Pump(HANDLE pipe) {
  Handle read_event{CreateEventW(nullptr, TRUE, FALSE, nullptr)};
  Handle write_event{CreateEventW(nullptr, TRUE, FALSE, nullptr)};
  if (!read_event.value || !write_event.value) return;
  std::array<uint8_t, 65536> chunk;
  std::vector<uint8_t> input, output;
  OVERLAPPED reading{}, writing{};
  bool read_pending = false, write_pending = false;
  ULONGLONG write_started = 0;
  SetConnected(true);
  while (connected_ && WaitForSingleObject(stop_, 0) == WAIT_TIMEOUT) {
    DWORD completed = 0;
    if (write_pending) {
      if (GetOverlappedResult(pipe, &writing, &completed, FALSE)) {
        write_pending = false;
        if (completed != output.size()) break;
        output.clear();
      } else if (GetLastError() != ERROR_IO_INCOMPLETE) break;
    }
    // One write and one read per turn keep both directions progressing.
    bool progress = false;
    if (!write_pending) {
      {
        std::lock_guard lock(mutex_);
        if (!connected_) break;
        if (!outgoing_.empty()) {
          output = std::move(outgoing_.front());
          outgoing_.pop_front();
          outgoing_bytes_ -= output.size();
        }
      }
      if (!output.empty()) {
        writing = {};
        writing.hEvent = write_event.value;
        ResetEvent(writing.hEvent);
        if (WriteFile(pipe, output.data(), static_cast<DWORD>(output.size()),
                      &completed, &writing)) {
          if (completed != output.size()) break;
          output.clear();
          progress = true;
        } else {
          if (GetLastError() != ERROR_IO_PENDING) break;
          write_pending = true;
          write_started = GetTickCount64();
        }
      }
    }

    DWORD count = 0;
    if (read_pending) {
      if (GetOverlappedResult(pipe, &reading, &count, FALSE)) {
        read_pending = false;
      } else if (GetLastError() != ERROR_IO_INCOMPLETE) break;
    } else {
      reading = {};
      reading.hEvent = read_event.value;
      ResetEvent(reading.hEvent);
      if (!ReadFile(pipe, chunk.data(), static_cast<DWORD>(chunk.size()),
                    &count, &reading)) {
        if (GetLastError() != ERROR_IO_PENDING) break;
        read_pending = true;
      }
    }
    if (!read_pending) {
      if (!count) break;
      input.insert(input.end(), chunk.begin(), chunk.begin() + count);
      bool valid = true;
      size_t consumed = 0;
      while (input.size() - consumed >= sizeof(uint32_t)) {
        uint32_t size = 0;
        std::memcpy(&size, input.data() + consumed, sizeof(size));
        if (!size || size > kMaxPacket) { valid = false; break; }
        if (input.size() - consumed < sizeof(size) + size) break;
        auto message = nlohmann::json::from_cbor(
            input.begin() + consumed + sizeof(size),
            input.begin() + consumed + sizeof(size) + size, true, false);
        if (!message.is_object() || !QueueIncoming(std::move(message), size)) {
          valid = false;
          break;
        }
        consumed += sizeof(size) + size;
      }
      if (!valid) break;
      if (consumed) input.erase(input.begin(), input.begin() + consumed);
      progress = true;
    }

    DWORD timeout = INFINITE;
    if (write_pending) {
      const auto elapsed = GetTickCount64() - write_started;
      if (elapsed >= 5000) break;
      timeout = static_cast<DWORD>(5000 - elapsed);
    }
    if (progress) continue;
    // The outstanding read wakes us on input or peer close. An auto-reset
    // event covers sends/reconnects between checking the queue and waiting.
    HANDLE waits[] = {stop_, wake_, read_event.value, write_event.value};
    const DWORD result = WaitForMultipleObjects(write_pending ? 4 : 3,
                                                waits, FALSE, timeout);
    if (result == WAIT_OBJECT_0 || result == WAIT_FAILED || result == WAIT_TIMEOUT)
      break;
  }
  // OVERLAPPED and its buffers must stay alive through cancellation.
  auto drain = [pipe](OVERLAPPED& operation) {
    CancelIoEx(pipe, &operation);
    DWORD unused = 0;
    GetOverlappedResult(pipe, &operation, &unused, TRUE);
  };
  if (read_pending) drain(reading);
  if (write_pending) drain(writing);
  SetConnected(false);
}
}  // namespace nexview
