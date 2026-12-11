#ifndef _AUTOSTART_H_
#define _AUTOSTART_H_

#include <string>

namespace nexview {

bool EnableAutostart(const std::string& appName);

bool DisableAutostart(const std::string& appName);

bool IsAutostartEnabled(const std::string& appName);

}  // namespace nexview
#endif