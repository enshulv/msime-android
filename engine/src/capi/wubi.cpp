#include "msime/capi/wubi.h"

#include "capi/handle.h"
#include "msime/providers/date_time.h"
#include "pipeline/code_words.h"
#include "pipeline/learning_ops.h"

using namespace msime;

extern "C" {

int msime_wubi_add_word(MsimeSession *session, const char *code, const char *text) {
    if (!session || !code || !text) return 0;
    if (!pipeline::add_code_word(session->data->words(), session->wubi, code, text,
                                 pipeline::seconds_of(local_now()))) {
        return 0;
    }
    session->session.refresh();
    return 1;
}

} // extern "C"
