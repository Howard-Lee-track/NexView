#ifndef _SESSION_HELPER_SHARED_H_
#define _SESSION_HELPER_SHARED_H_

#include <Windows.h>

#include <cstdint>
#include <string>

#include "secure_desktop_cursor_state.h"

namespace nexview {

inline constexpr wchar_t kNexViewSessionHelperPipePrefix[] =
    L"\\\\.\\pipe\\NexViewSessionHelper-";
inline constexpr wchar_t kNexViewSecureInputHelperPipePrefix[] =
    L"\\\\.\\pipe\\NexViewSecureInputHelper-";
inline constexpr char kNexViewSessionHelperStatusCommand[] = "status";
inline constexpr char kNexViewSecureInputKeyboardCommandPrefix[] =
    "keyboard:";
inline constexpr char kNexViewSecureInputMouseCommandPrefix[] = "mouse:";
inline constexpr char kNexViewSecureInputCaptureCommandPrefix[] = "capture:";
inline constexpr char kNexViewSecureInputCaptureStartCommandPrefix[] =
    "capture-start:";
inline constexpr char kNexViewSecureInputCaptureStopCommand[] =
    "capture-stop";
inline constexpr DWORD kNexViewSecureInputPipeBufferBytes = 16 * 1024 * 1024;
inline constexpr wchar_t kNexViewSecureDesktopFrameMappingPrefix[] =
    L"Global\\NexViewSecureDesktopFrame-";
inline constexpr wchar_t kNexViewSecureDesktopFrameReadyEventPrefix[] =
    L"Global\\NexViewSecureDesktopFrameReady-";
inline constexpr uint32_t kNexViewSecureDesktopFrameMagic = 0x50444E58;
// Version 3 distinguishes embedded, hidden and unavailable cursor states.
// The GUI and local session helper must be deployed together.
inline constexpr uint32_t kNexViewSecureDesktopFrameVersion = 3;

#pragma pack(push, 1)
struct NexViewSecureDesktopFrameHeader {
  uint32_t magic;
  uint32_t version;
  int32_t left;
  int32_t top;
  uint32_t width;
  uint32_t height;
  uint32_t payload_size;
  SecureDesktopCursorSnapshot cursor;
};

struct NexViewSecureDesktopSharedFrameHeader {
  uint32_t magic;
  uint32_t version;
  volatile uint32_t writing;
  uint32_t sequence;
  int32_t left;
  int32_t top;
  uint32_t width;
  uint32_t height;
  uint32_t payload_size;
  uint32_t buffer_size;
  SecureDesktopCursorSnapshot cursor;
};
#pragma pack(pop)

inline std::wstring GetNexViewSessionHelperPipeName(DWORD session_id) {
  return std::wstring(kNexViewSessionHelperPipePrefix) +
         std::to_wstring(session_id);
}

inline std::wstring GetNexViewSecureInputHelperPipeName(DWORD session_id) {
  return std::wstring(kNexViewSecureInputHelperPipePrefix) +
         std::to_wstring(session_id);
}

inline std::wstring GetNexViewSecureDesktopFrameMappingName(
    DWORD session_id) {
  return std::wstring(kNexViewSecureDesktopFrameMappingPrefix) +
         std::to_wstring(session_id);
}

inline std::wstring GetNexViewSecureDesktopFrameReadyEventName(
    DWORD session_id) {
  return std::wstring(kNexViewSecureDesktopFrameReadyEventPrefix) +
         std::to_wstring(session_id);
}

}  // namespace nexview

#endif
