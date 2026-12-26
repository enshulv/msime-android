#pragma once

#ifdef __cplusplus
extern "C" {
#endif

int msime_scheme_types_pinyin_letters(int scheme);
int msime_scheme_shuangpin_codes(int scheme);
int msime_scheme_full_pinyin(int scheme);
int msime_scheme_spells_zhuyin(int scheme);
int msime_scheme_spells_pinyin(int scheme);
int msime_scheme_loads_code_table(int scheme);

#ifdef __cplusplus
}
#endif
