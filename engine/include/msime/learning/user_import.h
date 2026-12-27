#pragma once

#include "msime/learning/user_data.h"

#include <map>
#include <string>
#include <vector>

namespace msime {
namespace learning {

// stage() reads and classifies a file without looking at the user data, so it may run on another thread.
// commit() writes a staged file and must run on the thread that owns the user data, after all staging is done.
class UserImport {
  public:
    UserImport(std::shared_ptr<UserData> data, LegacyCatalog catalog, std::shared_ptr<Files> files);

    // A ".tsv" path is a pre-journal word list, anything else a snapshot. Returns the lines of a word list that have
    // no place in the dictionaries, or -1 when the file cannot be read.
    int stage(const std::string &path);
    // Returns what UserData::merge_records returns, or -1 for a file that was not staged.
    int commit(const std::string &path);
    // UserData::persist(). May run on any thread.
    bool persist();

  private:
    std::shared_ptr<UserData> data_;
    LegacyCatalog catalog_;
    std::shared_ptr<Files> files_;
    std::map<std::string, std::vector<Record>> staged_;
    bool tables_grown_ = false;

    void grow_tables_once();
};

} // namespace learning
} // namespace msime
