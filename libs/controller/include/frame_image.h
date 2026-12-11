#ifndef _FRAME_IMAGE_H_
#define _FRAME_IMAGE_H_

#include <controller_session.h>

namespace nexview {
struct ImageRegion {
  int x = 0, y = 0, width = 0, height = 0;
};
struct FrameImage {
  int width = 0, height = 0;
  ImageRegion region;
  std::vector<uint8_t> png;
};
// Pure bounded conversion; safe on an encoding worker, never calls the session.
FrameImage EncodeFrameImage(const DecodedFrame &frame, ImageRegion region,
                            int max_edge, size_t max_bytes);
std::string ImageBase64(const std::vector<uint8_t> &bytes);
uint64_t FrameSignature(const DecodedFrame &frame, ImageRegion region);
} // namespace nexview

#endif
