#ifndef _D3D11_OPENGL_VIDEO_H_
#define _D3D11_OPENGL_VIDEO_H_

#include <memory>

#include "minirtc.h"

namespace nexview {

// Used only with the renderer's WGL context current. The returned texture is
// readable by GL until the next Convert or Reset, including on expose/redraw.
class D3D11OpenGlVideo {
 public:
  D3D11OpenGlVideo();
  ~D3D11OpenGlVideo();
  unsigned int Convert(const MiniRtcNativeVideoFrame& frame);
  void Reset();

 private:
  struct Impl;
  std::unique_ptr<Impl> impl_;
};

}  // namespace nexview

#endif
