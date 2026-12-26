from checks import apis, assets, changes, dependencies, docs, gradle, growth, places, secret_scan, settings_contract, translations
from checks.layout import CONTRACT, Layout
from checks.repo import Repo
from checks.report import Report


def run_checks(root, files=None, base=None):
    repo = Repo(root)
    report = Report()
    scoped = files is not None
    selected = [f for f in files if repo.exists(f)] if scoped else repo.files()
    if not repo.exists(CONTRACT):
        report.add("growth", CONTRACT, "模块归属表不存在", "从版本库恢复它")
    else:
        layout = Layout(repo.text(CONTRACT))
        dependencies.check(repo, layout, selected, report)
        apis.check(repo, layout, selected, report)
        growth.check(repo, layout, selected, report)
        places.check(repo, layout, selected, report)
    assets.check(repo, selected, report)
    secret_scan.check(repo, selected, report)
    docs.check(repo, selected, report, base)
    translations.check(repo, report)
    if not scoped or any(f.endswith((".gradle.kts", ".gradle")) or f == gradle.REGISTRY for f in selected):
        gradle.check(repo, report)
    if not scoped:
        settings_contract.check(repo, selected, report)
    if base:
        changes.check(repo, base, report)
    return report
