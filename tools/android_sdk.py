VARIABLES = ("ANDROID_HOME", "ANDROID_SDK_ROOT")


def from_environment(environment):
    return next((environment[name] for name in VARIABLES if environment.get(name)), None)
