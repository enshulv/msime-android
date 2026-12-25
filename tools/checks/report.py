class Finding:
    def __init__(self, rule, path, problem, fix, line=0):
        self.rule = rule
        self.path = path
        self.problem = problem
        self.fix = fix
        self.line = line

    def __str__(self):
        place = "%s:%d" % (self.path, self.line) if self.line else self.path
        return "%s [%s] %s\n    正确写法：%s" % (place, self.rule, self.problem, self.fix)


class Report:
    def __init__(self):
        self.findings = []
        self.notes = []

    def add(self, rule, path, problem, fix, line=0):
        self.findings.append(Finding(rule, path, problem, fix, line))

    def note(self, text):
        self.notes.append(text)
