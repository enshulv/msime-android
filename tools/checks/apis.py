import re

from checks import source

_EDITOR_TYPE = re.compile(r"\b(InputConnection|currentInputConnection|getCurrentInputConnection)\b")
_WRITES = ("commitText|setComposingText|setComposingRegion|finishComposingText|deleteSurroundingText"
           "|deleteSurroundingTextInCodePoints|sendKeyEvent|performEditorAction|performContextMenuAction|commitContent"
           "|commitCompletion|commitCorrection|setSelection|beginBatchEdit|endBatchEdit|replaceText|performPrivateCommand"
           "|clearMetaKeyStates|sendDownUpKeyEvents|sendKeyChar|sendDefaultEditorAction")
_GATEWAY_NAME = re.compile(r"\b(\w+)\s*(?::\s*EditorGateway\b|=\s*EditorGateway\s*\()")
_DECLARED = re.compile(r"\bfun\s+(?:[\w<>?]+\.)?(\w+)\s*\(|\bvoid\s+(\w+)\s*\(")
_EDITOR_WRITE = re.compile(r"(?:(?P<receiver>\b\w+)?[?!]*\.\s*|(?<![\w.]))\b(?P<name>%s)\s*\(" % _WRITES)
_PREFERENCES = re.compile(r"\b(getSharedPreferences|getDefaultSharedPreferences|PreferenceManager)\b")
_NATIVE = re.compile(r"\b(external)\s+fun\b|\b(native)\s+[\w\[\]<>.]+\s+\w+\s*\(")
_NETWORK = re.compile(
    r"\b(java\.net\.(?:HttpURLConnection|URL\b|URLConnection|Socket|ServerSocket|DatagramSocket|InetAddress)[\w]*"
    r"|javax\.net[\w.]*|okhttp3[\w.]*|io\.ktor[\w.]*|retrofit2[\w.]*|android\.net\.(?:http|Socket|LocalSocket)[\w.]*"
    r"|android\.webkit\.WebView|android\.app\.DownloadManager|HttpURLConnection|HttpsURLConnection|openConnection)\b"
    r"|\b(java\.net\.\*)|\.\s*(toURL)\s*\(|(?<![\w.])(URL)\s*\(")
_PLAINTEXT_SECRET = re.compile(
    r"\b(CredentialStore|TransportSecrets|transportSecrets|revealForTransport|Revealed"
    r"|SecretCipher|AesGcmCipher|KeystoreCipher)\b")
_GATE_BUILD = re.compile(r"(\bNetworkGate\s*\(|\bConsentRecords\b)")
_SETTINGS_REWRITER = re.compile(r"\b(SettingsTransfer)\s*\(")
_NATIVE_GRAPHICS_PROPERTY = re.compile(r"^[ \t]*graphicsMode[ \t]*[=:][ \t]*NATIVE\b", re.M)
_NATIVE_CONSTANT = re.compile(r"\bNATIVE\b")
_UNIT_TEST_ROOT = "app/src/test/"
_DRAWS_PIXELS_WITHOUT_AN_ENGINE = "app/src/test/kotlin/app/msime/android/skin/paint/"
_MAY_LOAD_THE_ENGINE = re.compile(r"\bapp\.msime\.android\.(?!skin\b)[\w*]+|\bMsimeEngine\b|\bloadLibrary\b")
_MEASURES_TEXT_WITHOUT_AN_ENGINE = (
    "app/src/test/kotlin/app/msime/android/keyboard/CandidateLargeFontTest.kt",
    "app/src/test/kotlin/app/msime/android/keyboard/EnglishPanelWidthTest.kt",
)
_ENGINE_NETWORK = re.compile(
    r'^[ \t]*#[ \t]*include[ \t]*[<"]((?:sys/socket|netinet/[\w/]+|netdb|arpa/[\w/]+|curl/[\w/]+|winsock2?)\.h)[>"]', re.M)


def _editor_writes(text):
    if not _EDITOR_TYPE.search(text):
        return []
    gateways = set(_GATEWAY_NAME.findall(text))
    declared = {name for groups in _DECLARED.findall(text) for name in groups if name}
    found = []
    for match in _EDITOR_WRITE.finditer(text):
        name, receiver = match.group("name"), match.group("receiver")
        dotted = text[:match.start("name")].rstrip().endswith(".")
        if receiver in gateways or (not dotted and name in declared):
            continue
        if not dotted and re.search(r"\b(?:fun|void)\s+(?:[\w<>?]+\.)?$", text[max(0, match.start() - 60):match.start("name")]):
            continue
        found.append((match.start("name"), name))
    return found


def _matches(pattern):
    def find(text):
        return [(m.start(), next((g for g in m.groups() if g), m.group())) for m in pattern.finditer(text)]

    return find


_NAMED_SCHEME = r"\b(?:EngineScheme|ChineseScheme)\s*\.\s*[A-Z][A-Z0-9_]*\b"
_SCHEME_BRANCH = re.compile(
    r"[=!]==?\s*%s|%s\s*[=!]==?|%s\s*->|\b(?:setOf|listOf|arrayOf)\s*\([^()]*?%s"
    r"|\bimport\s+[\w.]+\.(?:EngineScheme|ChineseScheme)\.(?:\w+|\*)" % ((_NAMED_SCHEME,) * 4))

RULES = (
    ("input-connection", _editor_writes, lambda key, area: key == "ime/EditorGateway",
     "写编辑框（%s）", "调用 ime.EditorGateway 的方法；只有它能写 InputConnection"),
    ("shared-preferences", _matches(_PREFERENCES), lambda key, area: area == "settings",
     "直接读写 SharedPreferences（%s）", "设置经 settings 包读写；别的数据放 data 包的仓库类，文件格式归它"),
    ("network", _matches(_NETWORK), lambda key, area: area == "net",
     "在 net 之外联网（%s）", "经 net 包发请求，代理、超时、重试和脱敏只在那里"),
    ("credential-plaintext", _matches(_PLAINTEXT_SECRET), lambda key, area: area in ("credentials", "net"),
     "在 credentials、net 之外引用密钥明文入口（%s）",
     "看状态、保存、删除用 CredentialEditor；发请求把 CredentialVault 交给 NetClient，密钥经 NetRequest.secrets 附加"),
    ("scheme-branch", _matches(_SCHEME_BRANCH), lambda key, area: key == "ime/SchemeNumbers",
     "按名字判断输入方案（%s）", "按能力问引擎（engine/SchemeNative.kt）；缺的能力加进 msime/types/scheme_traits.h"),
    ("network-gate", _matches(_GATE_BUILD),
     lambda key, area: key == "services/NetworkNotices" or area == "net",
     "在闸门的装配处之外自造联网闸门（%s）", "用 NetworkNotices.gate，只给按钮或只给测试用的用 NetworkGate 的两个常量"),
    ("settings-restore", _matches(_SETTINGS_REWRITER),
     lambda key, area: key in ("services/Backups", "settings/SettingsTransfer"),
     "在备份装配处之外组装恢复（%s）", "经 services.Backups 取备份仓库，恢复写设置要过联网确认"),
    ("native", _matches(_NATIVE), lambda key, area: area == "engine",
     "在 engine 包之外声明 %s 函数", "JNI 入口只放 engine 包，别处调它的 Kotlin 接口"),
)


_READS_STRING_TEMPLATES = ("credential-plaintext",)
_JNI_NETWORK = re.compile(r'"(javax?/net/[\w/$]+)')
_NATIVE_ROOT = "app/src/main/cpp/"
_TEST_PAGE_ROOT = "app/src/debug/kotlin/app/msime/android/e2e/"
_TEST_PAGE_HOSTS = ("android.webkit.WebView",)

_SCHEME_NAME = re.compile(r"\bInputScheme\s*::\s*\w+")
_SCHEME_OWNERS = ("schemes/", "types/scheme_traits.h")
_SCHEME_RULE = "input-scheme"
_DECLARATION_ORDER = re.compile(r"\.\s*(ordinal)\b|\b(entries\s*\[)|\b(values\(\)\s*\[)")
_BRIDGE_RULE = "bridge-order"


def check(repo, layout, files, report):
    ceilings = {(e["rule"], e["file"]): e["max"] for e in layout.legacy.get("api", [])}
    for path in files:
        inner = layout.engine_file(path)
        if inner is not None or (path.startswith(_NATIVE_ROOT) and not path.endswith(".txt")):
            _check_engine(repo, path, report)
        if inner is not None and not inner.startswith(_SCHEME_OWNERS):
            found = _matches(_SCHEME_NAME)(source.code_only(repo.text(path)))
            _hold(report, path, source.code_only(repo.text(path)), found, ceilings.get((_SCHEME_RULE, _stem(inner))),
                  _SCHEME_RULE, "在 schemes/ 之外点名输入方案（%s）",
                  "按能力问 traits_of(scheme) 或 query.traits；缺的能力加进 msime/types/scheme_traits.h")
        if path.startswith(_UNIT_TEST_ROOT):
            _check_unit_test_graphics(repo, path, report)
        key = layout.android_file(path)
        if key is None:
            continue
        text = source.code_only(repo.text(path))
        with_strings = source.without_comments(repo.text(path))
        area = layout.area(key)
        if area == "engine" or _NATIVE.search(text):
            _hold(report, path, text, _matches(_DECLARATION_ORDER)(text), ceilings.get((_BRIDGE_RULE, key)),
                  _BRIDGE_RULE, "跨 JNI 的编号取自声明顺序（%s）",
                  "枚举写进 contracts/enums.toml 生成，传 code，按 code 找回")
        for rule, find, exempt, problem, fix in RULES:
            if exempt(key, area):
                continue
            hits = find(with_strings if rule in _READS_STRING_TEMPLATES else text)
            if rule == "network" and path.startswith(_TEST_PAGE_ROOT):
                hits = [(offset, name) for offset, name in hits if name not in _TEST_PAGE_HOSTS]
            _hold(report, path, text, hits, ceilings.get((rule, key)), rule, problem, fix)


def _stem(inner):
    return inner.rsplit(".", 1)[0]


def _hold(report, path, text, hits, ceiling, rule, problem, fix):
    if ceiling is None:
        for offset, name in hits:
            report.add("api", path, problem % name, fix, source.line_of(text, offset))
    elif len(hits) > ceiling:
        report.add("api", path, "%s 处%s，超过 legacy 登记的上限 %d" % (len(hits), problem % rule, ceiling), fix,
                   source.line_of(text, hits[-1][0]))
    elif len(hits) < ceiling:
        report.note("%s 的 %s 现在是 %d 处，请把 contracts/boundaries.toml 里的 max 从 %d 调到 %d"
                    % (path, rule, len(hits), ceiling, len(hits)))


def _check_pixel_test(repo, path, report):
    code = source.code_only(repo.text(path))
    for match in _MAY_LOAD_THE_ENGINE.finditer(code):
        report.add("api", path, "用 GraphicsMode.NATIVE 的画法用例引用了 %s，可能载入引擎" % match.group(),
                   "这个包里的用例只引用 app.msime.android.skin；要用别的包就放到包外，用 LEGACY 图形模式",
                   source.line_of(code, match.start()))


def _check_unit_test_graphics(repo, path, report):
    if path in _MEASURES_TEXT_WITHOUT_AN_ENGINE:
        return
    if path.startswith(_DRAWS_PIXELS_WITHOUT_AN_ENGINE) and path.endswith((".kt", ".java")):
        _check_pixel_test(repo, path, report)
        return
    if path.endswith("/robolectric.properties"):
        match = _NATIVE_GRAPHICS_PROPERTY.search(repo.text(path))
    elif path.endswith((".kt", ".java")):
        text = source.code_only(repo.text(path))
        match = _NATIVE_CONSTANT.search(text) if "GraphicsMode" in text else None
    else:
        return
    if match:
        report.add("api", path, "单测里用了 GraphicsMode.NATIVE",
                   "合跑时引擎库会被另一个类加载器重复载入；缺字形这类判断换成可替换的函数",
                   source.line_of(repo.text(path), match.start()))


def _check_engine(repo, path, report):
    text = source.without_comments(repo.text(path))
    for match in [*_ENGINE_NETWORK.finditer(text), *_JNI_NETWORK.finditer(text)]:
        report.add("api", path, "原生代码联网（%s）" % match.group(1),
                   "引擎不联网；请求在 Android 端的 net 包发，结果按外部候选带版本号送进引擎",
                   source.line_of(text, match.start()))
