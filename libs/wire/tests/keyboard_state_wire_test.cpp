#include <iostream>
#include <string>

#include <remote_action.h>

namespace {

bool ExpectEqual(const char* name, size_t actual, size_t expected) {
  if (actual == expected) {
    return true;
  }

  std::cerr << name << " mismatch\n"
            << "  expected: " << expected << "\n"
            << "  actual:   " << actual << "\n";
  return false;
}

bool ExpectTrue(const char* name, bool value) {
  if (value) {
    return true;
  }

  std::cerr << name << " expected true\n";
  return false;
}

}  // namespace

int main() {
  bool ok = true;
  ok &= ExpectEqual("mouse type", nexview::ControlType::mouse, 0);
  ok &= ExpectEqual("keyboard type", nexview::ControlType::keyboard, 1);
  ok &= ExpectEqual("audio_capture type", nexview::ControlType::audio_capture,
                    2);
  ok &= ExpectEqual("host_infomation type",
                    nexview::ControlType::host_infomation, 3);
  ok &= ExpectEqual("display_id type", nexview::ControlType::display_id, 4);
  ok &= ExpectEqual("service_status type",
                    nexview::ControlType::service_status, 5);
  ok &= ExpectEqual("service_command type",
                    nexview::ControlType::service_command, 6);
  ok &= ExpectEqual("keyboard_state type",
                    nexview::ControlType::keyboard_state, 7);
  ok &= ExpectEqual("cursor_state type", nexview::ControlType::cursor_state,
                    8);

  nexview::RemoteAction action{};
  action.type = nexview::ControlType::keyboard_state;
  action.ks.seq = 42;
  action.ks.pressed_count = 2;
  action.ks.pressed_keys[0] = {65, 30, false};
  action.ks.pressed_keys[1] = {0xA3, 29, true};

  const std::string json = action.to_json();

  nexview::RemoteAction parsed{};
  ok &= ExpectTrue("parse keyboard_state", parsed.from_json(json));
  ok &= ExpectEqual("parsed type", parsed.type,
                    nexview::ControlType::keyboard_state);
  ok &= ExpectEqual("parsed seq", parsed.ks.seq, 42);
  ok &= ExpectEqual("parsed pressed_count", parsed.ks.pressed_count, 2);
  ok &= ExpectEqual("parsed key 0", parsed.ks.pressed_keys[0].key_value, 65);
  ok &= ExpectEqual("parsed scan 0", parsed.ks.pressed_keys[0].scan_code, 30);
  ok &= ExpectTrue("parsed extended 0", !parsed.ks.pressed_keys[0].extended);
  ok &= ExpectEqual("parsed key 1", parsed.ks.pressed_keys[1].key_value, 0xA3);
  ok &= ExpectEqual("parsed scan 1", parsed.ks.pressed_keys[1].scan_code, 29);
  ok &= ExpectTrue("parsed extended 1", parsed.ks.pressed_keys[1].extended);

  return ok ? 0 : 1;
}
