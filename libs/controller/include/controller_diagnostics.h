#ifndef _CONTROLLER_DIAGNOSTICS_H_
#define _CONTROLLER_DIAGNOSTICS_H_

#include <string>

namespace nexview {
void InitializeControllerDiagnostics(const std::string &directory);
void WriteControllerDiagnostic(const std::string &message) noexcept;
}

#endif
