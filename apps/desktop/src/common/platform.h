#ifndef _PLATFORM_H_
#define _PLATFORM_H_

#include <string>

namespace nexview {

std::string GetMac();
std::string GetHostName();
bool IsWaylandSession();

}  // namespace nexview
#endif
