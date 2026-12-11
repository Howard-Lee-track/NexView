#ifndef _ABOUT_CATALOG_H_
#define _ABOUT_CATALOG_H_

#include <string>

#include "nexview_ui.h"

namespace nexview::about {

void SetInstalledReleaseNotes(const slint::ComponentHandle<ui::MainWindow>& window,
                              const std::string& language);

}  // namespace nexview::about

#endif
