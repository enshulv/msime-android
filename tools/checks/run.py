from checks import apis, assets, changes, dependencies, docs, engine_access, gradle, growth, han_literals, mode_list, notices, places, privacy, readers, secret_scan, service_wiring, session_wiring, settings_contract, single_writer, source_lists, startup_class, translations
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
        engine_access.check(repo, layout, selected, report)
        growth.check(repo, layout, selected, report)
        places.check(repo, layout, selected, report)
        gradle.check_min_sdk(repo, layout.min_sdk_max, report)
        privacy.check(repo, layout, selected, report, base)
    assets.check(repo, selected, report)
    source_lists.check(repo, selected, report)
    mode_list.check(repo, report)
    service_wiring.check(repo, report)
    session_wiring.check(repo, report)
    startup_class.check(repo, report)
    single_writer.check(repo, selected, report)
    secret_scan.check(repo, selected, report)
    notices.check(repo, report)
    docs.check(repo, selected, report, base)
    translations.check(repo, report)
    han_literals.check(repo, selected, report)
    if not scoped or any(f.endswith((".gradle.kts", ".gradle")) or f == gradle.REGISTRY for f in selected):
        gradle.check(repo, report)
    if not scoped:
        settings_contract.check(repo, selected, report)
        readers.check(repo, report)
        source_lists.check_generated(repo, report)
    if base:
        changes.check(repo, base, report)
    return report
