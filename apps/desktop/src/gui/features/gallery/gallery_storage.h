#ifndef _GALLERY_STORAGE_H_
#define _GALLERY_STORAGE_H_

#include <filesystem>
#include <string>

namespace nexview::gallery {
bool WriteAtomically(const std::filesystem::path &path,
                     const std::string &text);
}  // namespace nexview::gallery

#endif
