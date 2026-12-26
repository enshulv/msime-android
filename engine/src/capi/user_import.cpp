#include "msime/capi/user_import.h"

#include "capi/legacy_catalog.h"
#include "msime/learning/user_import.h"
#include "msime/resources/dictionary.h"

#include <memory>
#include <string>

using namespace msime;

struct MsimeUserImport {
    Dictionary pinyin;
    std::unique_ptr<learning::UserImport> incoming;
};

extern "C" {

MsimeUserImport *msime_user_import_open(const char *pinyin_dict_path, const char *user_data_directory) {
    if (!pinyin_dict_path || !user_data_directory || !*user_data_directory) return nullptr;
    auto opened = std::make_unique<MsimeUserImport>();
    const std::string path(pinyin_dict_path);
    if (!opened->pinyin.load(path)) return nullptr;
    const size_t slash = path.find_last_of("/\\");
    const std::string directory = slash == std::string::npos ? std::string(".") : path.substr(0, slash);
    const learning::LegacyCatalog catalog = legacy_catalog(opened->pinyin, directory);
    opened->incoming = std::make_unique<learning::UserImport>(learning::UserData::open(user_data_directory, catalog),
                                                              catalog, learning::system_files());
    return opened.release();
}

int msime_user_import_stage(MsimeUserImport *import, const char *path) {
    return import && path ? import->incoming->stage(path) : -1;
}

int msime_user_import_commit(MsimeUserImport *import, const char *path) {
    return import && path ? import->incoming->commit(path) : -1;
}

int msime_user_import_persist(MsimeUserImport *import) {
    return import && import->incoming->persist() ? 1 : 0;
}

void msime_user_import_close(MsimeUserImport *import) {
    delete import;
}

} // extern "C"
