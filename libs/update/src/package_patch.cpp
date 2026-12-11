#include "package_patch.h"

#include <zstd.h>

#include <fstream>
#include <memory>
#include <stdexcept>
#include <vector>

namespace nexview::updater {
void ApplyPackagePatch(const std::filesystem::path& base,
                       const std::filesystem::path& patch,
                       const std::filesystem::path& output,
                       std::uint64_t result_size,
                       const std::function<bool()>& cancelled) {
  const auto base_size = std::filesystem::file_size(base);
  if (!base_size || base_size > kMaxPatchBase ||
      !result_size || result_size > kMaxPatchBase) {
    throw std::runtime_error("Unsupported update patch size");
  }
  std::vector<char> prefix(static_cast<std::size_t>(base_size));
  std::ifstream base_file(base, std::ios::binary);
  if (!base_file.read(prefix.data(), prefix.size()) || base_file.peek() != EOF)
    throw std::runtime_error("Cannot read the update base package");
  std::ifstream input(patch, std::ios::binary);
  std::ofstream result(output, std::ios::binary | std::ios::trunc);
  std::unique_ptr<ZSTD_DCtx, decltype(&ZSTD_freeDCtx)> context(ZSTD_createDCtx(), ZSTD_freeDCtx);
  if (!input || !result || !context ||
      ZSTD_isError(ZSTD_DCtx_setParameter(context.get(), ZSTD_d_windowLogMax, 27)) ||
      ZSTD_isError(ZSTD_DCtx_refPrefix(context.get(), prefix.data(), prefix.size()))) {
    throw std::runtime_error("Cannot initialize update patch");
  }

  std::vector<char> in_buffer(ZSTD_DStreamInSize());
  std::vector<char> out_buffer(ZSTD_DStreamOutSize());
  std::uint64_t written = 0;
  size_t remaining = 1;
  while (input.read(in_buffer.data(), in_buffer.size()) || input.gcount()) {
    ZSTD_inBuffer in{in_buffer.data(), static_cast<std::size_t>(input.gcount()), 0};
    bool flush = false;
    do {
      if (cancelled()) throw std::runtime_error("Update cancelled");
      if (!remaining) throw std::runtime_error("Unexpected data after update patch");
      ZSTD_outBuffer out{out_buffer.data(), out_buffer.size(), 0};
      remaining = ZSTD_decompressStream(context.get(), &out, &in);
      if (ZSTD_isError(remaining) || out.pos > result_size - written)
        throw std::runtime_error("Update patch could not be decoded");
      result.write(out_buffer.data(), out.pos);
      written += out.pos;
      if (!result) throw std::runtime_error("Cannot write reconstructed package");
      flush = remaining != 0 && out.pos == out.size;
    } while (in.pos < in.size || flush);
  }
  result.close();
  if (!result || !input.eof() || remaining || written != result_size)
    throw std::runtime_error("Incorrect reconstructed package size");
}
}
