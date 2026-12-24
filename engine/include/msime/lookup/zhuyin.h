#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/lookup/lattice.h"
#include "msime/resources/dictionary.h"
#include "msime/types/candidate.h"
#include "msime/types/reading.h"

#include <string>
#include <vector>

namespace msime {

// Decode a Dachen key sequence against the zhuyin dictionary (keys are
// space-separated bopomofo syllables, tone 1 unmarked).
std::vector<Candidate> decode_zhuyin(const std::string &keys, const ZhuyinParse &parse, const Dictionary &dict,
                                     const UserDictionary &user, const DecodeOptions &options);

} // namespace msime
