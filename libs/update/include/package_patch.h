#pragma once

#include <cstdint>
#include <filesystem>
#include <functional>

namespace nexview::updater {
// The caller verifies both inputs and the reconstructed package against the
// signed manifest before passing any file to a platform installer.
inline constexpr std::uint64_t kMaxPatchBase = 64 * 1024 * 1024;
void ApplyPackagePatch(const std::filesystem::path& base,
                       const std::filesystem::path& patch,
                       const std::filesystem::path& output,
                       std::uint64_t result_size,
                       const std::function<bool()>& cancelled);
}
