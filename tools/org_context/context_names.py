"""平台、标准库和常用工具的名字：文档写到它们时仓里不需要有。项目自己登记的依赖在仓内文件里，本来就找得到。"""
OUTSIDE = frozenset("""
Activity AlarmManager AlertDialog Application Animator AnimatorSet AsyncTask AudioManager
AudioRecord AccessibilityService AccessibilityNodeInfo Binder BroadcastReceiver Bundle Canvas ClipData
ClipboardManager ColorStateList ComponentName ContentProvider ContentResolver ContentValues Context Cursor
DataStore DialogFragment DisplayMetrics Drawable EditText EditorInfo ExtractedText FileProvider
ForegroundService Fragment FrameLayout GestureDetector GridLayoutManager Handler HandlerThread ImageView
InputBinding InputConnection InputMethod InputMethodManager InputMethodService InputMethodSubtype Insets Intent
KeyEvent KeyboardView LayoutInflater LinearLayout LinearLayoutManager ListView LiveData Looper
MediaPlayer MessageQueue MotionEvent NestedScrollView Notification NotificationManager OnBackPressedDispatcher OnGlobalLayoutListener
OnPreDrawListener PackageInstaller PackageManager Paint PendingIntent PopupWindow PowerManager RecognizerIntent
RecyclerView RemoteViews RippleDrawable ScrollView SeekBar Service SharedPreferences SoundPool
SpannableString SpeechRecognizer StateFlow SurfaceView TextView TextToSpeech Toast TypedValue
Typeface UserManager ValueAnimator VibrationEffect Vibrator VibratorManager View ViewGroup
ViewModel ViewPager ViewTreeObserver WebView WindowInsets WindowManager WorkManager Worker
DocumentsContract MediaStore StorageManager KeyStore KeyChain Cipher Dispatchers CoroutineScope
Flow Job MainScope Thread Executor Executors ExecutorService Future
CompletableFuture AtomicReference ConcurrentHashMap StandardCharsets ByteBuffer MappedByteBuffer FileChannel Files
Path Paths StrictMode BuildConfig Robolectric JUnit Gradle Kotlin
Java Android AndroidX GitHub GitLab OkHttp Retrofit JSONObject
JSONArray SQLite SQLiteDatabase SQLiteOpenHelper Room ProGuard AndroidManifest Logcat
CMake Ninja ClangFormat OpenAI DeepSeek MainActivity onCreate onStart
onResume onPause onStop onDestroy onCreateInputView onCreateCandidatesView onStartInput onStartInputView
onFinishInput onFinishInputView onUpdateSelection onKeyDown onKeyUp onComputeInsets onEvaluateInputViewShown onEvaluateFullscreenMode
onConfigurationChanged onTrimMemory onTouchEvent onDraw onMeasure onLayout commitText setComposingText
setComposingRegion finishComposingText deleteSurroundingText deleteSurroundingTextInCodePoints getTextBeforeCursor getTextAfterCursor getSelectedText performEditorAction
performContextMenuAction sendKeyEvent beginBatchEdit endBatchEdit commitCorrection requestCursorUpdates switchInputMethod requestHideSelf
imeOptions inputType TYPE_CLASS_TEXT TYPE_CLASS_NUMBER IME_ACTION_DONE IME_ACTION_SEARCH IME_ACTION_SEND IME_ACTION_GO
IME_FLAG_NO_PERSONALIZED_LEARNING FLAG_SECURE HIDE_WINDOW_GAINED_FOCUS_WITHOUT_EDITOR RECORD_AUDIO BIND_INPUT_METHOD POST_NOTIFICATIONS INTERNET VIBRATE
WRITE_EXTERNAL_STORAGE ACTION_PROCESS_TEXT Unicode JNIEnv JavaVM JNI_OnLoad RegisterNatives NewStringUTF
GetStringUTFChars AddressSanitizer UndefinedBehaviorSanitizer content_type user_agent max_tokens size_t uint8_t
uint16_t uint32_t uint64_t int32_t int64_t string_view unique_ptr shared_ptr
optional_t
JobScheduler AndroidCAStore FOREGROUND_SERVICE_MICROPHONE dataExtractionRules fullBackupContent hasGlyph
""".split())
HEADERS = frozenset("""
sqlite3.h jni.h android/log.h android/asset_manager.h cstdint cstring cstdio cstdlib string vector AndroidManifest.xml build.gradle settings.gradle gradle.properties local.properties
""".split())
PACKAGES = ('std::', 'android.', 'androidx.', 'java.', 'javax.', 'kotlin.', 'kotlinx.', 'R.')


def is_outside_name(written):
    """按整个写法判：标准包前缀、标准头文件、构建产物，或每一段都是已知名字。"""
    plain = written.split('(')[0]
    if plain.startswith(PACKAGES) or plain in HEADERS or '/build/outputs/' in plain:
        return True
    parts = [part for part in plain.replace('::', '.').split('.') if part]
    return bool(parts) and all(part in OUTSIDE or part.isupper() and len(part) <= 3 for part in parts)
