#ifndef _PRIVACY_COVER_RENDERER_H_
#define _PRIVACY_COVER_RENDERER_H_

#include "../privacy_band_ipc.h"

namespace nexview {

// Paints the local, opaque cover. The caller owns the HWND and its DPI context.
bool DrawPrivacyCover(HDC dc, const RECT& rect, UINT dpi, HINSTANCE module,
                      const wchar_t* unlock_hint, PrivacyCoverStyle style);

}  // namespace nexview

#endif  // _PRIVACY_COVER_RENDERER_H_
