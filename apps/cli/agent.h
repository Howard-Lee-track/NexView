#ifndef _AGENT_H_
#define _AGENT_H_

#include <controller_session.h>

namespace nexview::cli {
int Agent(int output_fd, SessionOptions options, int password_fd,
          bool video_websocket = false);
}

#endif
