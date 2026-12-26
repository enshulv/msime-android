#include "msime/capi/language_model.h"

#include "capi/handle.h"
#include "msime/resources/language_model.h"

#include <memory>

using namespace msime;

struct MsimeLanguageModel {
    std::shared_ptr<LanguageModel> model;
};

extern "C" {

MsimeLanguageModel *msime_language_model_open(const char *path) {
    if (!path) return nullptr;
    auto model = std::make_shared<LanguageModel>();
    if (!model->load(path)) return nullptr;
    return new MsimeLanguageModel{std::move(model)};
}

void msime_language_model_free(MsimeLanguageModel *model) {
    delete model;
}

void msime_language_model_on_guard(MsimeLanguageModel *model, void (*report)(void)) {
    if (model) model->model->on_guard(report);
}

void msime_set_language_model(MsimeSession *session, MsimeLanguageModel *model) {
    const std::unique_ptr<MsimeLanguageModel> owned(model);
    if (session) session->pinyin.use_language_model(owned ? owned->model : nullptr);
}

} // extern "C"
