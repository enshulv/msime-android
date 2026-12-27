import posixpath
import tomllib

CONTRACT = "contracts/boundaries.toml"
ENGINE_EXTENSIONS = (".cpp", ".cc", ".h", ".hpp", ".inc", ".c")
ANDROID_EXTENSIONS = (".kt", ".java")


class Layout:
    def __init__(self, text):
        data = tomllib.loads(text)
        self.data = data
        self.engine_roots = data["engine"]["source_roots"]
        self.layer_of = {name: index for index, layer in enumerate(data["engine"]["layers"]) for name in layer}
        self.package = data["android"]["package"]
        self.android_source_roots = data["android"]["source_roots"]
        self.android_roots = [r + "/" + self.package.replace(".", "/") for r in self.android_source_roots]
        self.packages = data["android"]["packages"]
        self.min_sdk_max = data["android"].get("min_sdk_max")
        self.never_receives_typed_input = data["android"].get("never_receives_typed_input", [])
        self.limits = data.get("limit", [])
        self.legacy = data.get("legacy", {})
        self.acts_as = {e["file"]: e["acts_as"] for e in self.legacy.get("android_file", [])}
        self.legacy_packages = {name.split("/")[0] for name in self.acts_as}

    def engine_file(self, path):
        for root in self.engine_roots:
            if path.startswith(root + "/") and path.endswith(ENGINE_EXTENSIONS):
                return path[len(root) + 1:]
        return None

    def engine_module(self, inner):
        return inner.split("/")[0].split(".")[0]

    def include_target(self, includer_inner, include):
        if include.startswith("."):
            include = posixpath.normpath(posixpath.join(posixpath.dirname(includer_inner), include))
            include = include.split("include/msime/")[-1].lstrip("./")
        elif include.startswith("msime/"):
            include = include[len("msime/"):]
        elif "/" not in include:
            include = posixpath.join(posixpath.dirname(includer_inner), include)
        return self.engine_module(include)

    def android_file(self, path):
        for root in self.android_roots:
            if path.startswith(root + "/") and path.endswith(ANDROID_EXTENSIONS):
                return posixpath.splitext(path[len(root) + 1:])[0]
        return None

    def area(self, key):
        if self.acts_as.get(key) in self.packages:
            return self.acts_as[key]
        parts = self.acts_as.get(key, key).split("/")
        if len(parts) > 2 and parts[0] == "services":
            return "services." + parts[1]
        return self.registered_package(parts[:-1]) or parts[0]

    def registered_package(self, parts):
        for length in range(len(parts), 0, -1):
            name = "/".join(parts[:length])
            if name in self.packages:
                return name
        return None
