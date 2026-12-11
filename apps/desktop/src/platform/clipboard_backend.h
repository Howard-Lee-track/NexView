#ifndef NEXVIEW_PLATFORM_CLIPBOARD_BACKEND_H_
#define NEXVIEW_PLATFORM_CLIPBOARD_BACKEND_H_

namespace nexview::platform {

bool ClipboardMonitoring();
void HandleClipboardChange();
void RunClipboardMonitor(int check_interval_ms);
void WakeClipboardMonitor();

}  // namespace nexview::platform

#endif  // NEXVIEW_PLATFORM_CLIPBOARD_BACKEND_H_
