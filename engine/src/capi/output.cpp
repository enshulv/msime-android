#include "msime/capi/output.h"

#include "capi/handle.h"
#include "msime/output.h"

using namespace msime;

struct MsimeConverter {
    Converter converter;
};

extern "C" {

MsimeConverter *msime_load_converter(const char *directory) {
    return new MsimeConverter{Converter::load(directory ? directory : "")};
}

void msime_use_converter(MsimeSession *session, MsimeConverter *converter) {
    if (session && converter) session->session.state<ShownText>().converter = std::move(converter->converter);
    delete converter;
}

void msime_set_region(MsimeSession *session, const char *country) {
    if (session) session->session.state<ShownText>().region = region_for_country(country ? country : "");
}

const char *msime_convert_text(MsimeSession *session, const char *text) {
    if (!session || !text) return "";
    Session &owner = session->session;
    session->buffer = owner.state<ShownText>().converted(text, owner.options());
    return session->buffer.c_str();
}

} // extern "C"
