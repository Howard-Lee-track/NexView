#ifndef _CUDA_GRAPHICS_H_
#define _CUDA_GRAPHICS_H_

namespace nexview {

// Call before SDL or Slint initializes EGL/GLX. Select NVIDIA on hybrid
// systems with a PRIME offload GPU screen so GL can share NVDEC buffers.
// Keep the default driver when NVIDIA already owns the display or the
// display server does not advertise offload support.
void ConfigureLinuxCudaGraphics();

}  // namespace nexview

#endif
