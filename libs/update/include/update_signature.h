#pragma once

#include <string_view>

namespace nexview::updater {
bool IsLowerHex(std::string_view value, std::size_t length);
bool VerifySignature(std::string_view payload, std::string_view signature,
                     std::string_view public_key);
}
