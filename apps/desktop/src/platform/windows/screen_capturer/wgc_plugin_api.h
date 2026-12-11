#ifndef _WGC_PLUGIN_API_H_
#define _WGC_PLUGIN_API_H_

#include "screen_capturer.h"

namespace nexview {
class ScreenCapturer;
}

#if defined(_WIN32) && defined(NEXVIEW_WGC_PLUGIN_BUILD)
#define NEXVIEW_WGC_PLUGIN_API __declspec(dllexport)
#else
#define NEXVIEW_WGC_PLUGIN_API
#endif

extern "C" {
using NexViewWgcReadFrameRate = int (*)(const void* context);
NEXVIEW_WGC_PLUGIN_API nexview::ScreenCapturer*
NexViewCreateWgcCapturer();
NEXVIEW_WGC_PLUGIN_API void NexViewDestroyWgcCapturer(
    nexview::ScreenCapturer* capturer);
// Optional extensions; they do not change ScreenCapturer's virtual ABI.
NEXVIEW_WGC_PLUGIN_API nexview::ScreenCapturer*
NexViewCreateWgcCapturerWithFrameRate(NexViewWgcReadFrameRate read_rate,
                                        const void* context);
NEXVIEW_WGC_PLUGIN_API int NexViewSetWgcCursorCapture(
    nexview::ScreenCapturer* capturer, bool enabled);
NEXVIEW_WGC_PLUGIN_API bool NexViewWgcFrameCapturesCursor();
}

#endif
