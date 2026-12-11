#ifndef _GUI_STATE_H_
#define _GUI_STATE_H_

#include "application/application_state.h"
#include "runtime/runtime_state.h"

namespace nexview::gui_detail {

struct GuiState : ApplicationState, RuntimeState {};

} // namespace nexview::gui_detail

#endif