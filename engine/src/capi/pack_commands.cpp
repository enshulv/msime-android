#include "msime/capi/pack_commands.h"

#include "capi/handle.h"

#include <memory>

void msime_set_pack_commands(MsimeSession *session, const char *lines) {
    if (!session || !lines) return;
    auto commands = std::make_shared<msime::PackCommands>();
    commands->replace(lines);
    session->pinyin.use_pack_commands(std::move(commands));
    session->session.refresh();
}
