#pragma once

#ifdef __cplusplus
extern "C" {
#endif

typedef struct MsimeHandwriting MsimeHandwriting;

MsimeHandwriting *msime_handwriting_open(const char *model_path);
void msime_handwriting_close(MsimeHandwriting *recognizer);

int msime_handwriting_recognize(MsimeHandwriting *recognizer, int width, int height, const int *stroke_sizes,
                                int stroke_count, const int *points, int limit);
const char *msime_handwriting_result(const MsimeHandwriting *recognizer, int index);

#ifdef __cplusplus
}
#endif
