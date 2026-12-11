#include <mutex>

#include "captured_cursor_state.h"
#include "path_manager.h"
#include "rd_log.h"
#include "screen_capturer_wgc.h"
#include "wgc_plugin_api.h"

namespace {

void InitializePluginLogger() {
  static std::once_flag once;
  std::call_once(once, []() {
    nexview::PathManager path_manager("NexView");
    nexview::InitLogger(path_manager.GetLogPath().string(), "nexview-wgc");
  });
}

}  // namespace

extern "C" {

nexview::ScreenCapturer* NexViewCreateWgcCapturer() {
  return NexViewCreateWgcCapturerWithFrameRate(nullptr, nullptr);
}

nexview::ScreenCapturer* NexViewCreateWgcCapturerWithFrameRate(
    NexViewWgcReadFrameRate read_rate, const void* context) {
  InitializePluginLogger();
  return new nexview::ScreenCapturerWgc(read_rate, context);
}

void NexViewDestroyWgcCapturer(nexview::ScreenCapturer* capturer) {
  delete capturer;
}

int NexViewSetWgcCursorCapture(nexview::ScreenCapturer* capturer, bool enabled) {
  return static_cast<nexview::ScreenCapturerWgc*>(capturer)->SetCursorCapture(enabled);
}

bool NexViewWgcFrameCapturesCursor() {
  return nexview::current_frame_has_cursor;
}
}
