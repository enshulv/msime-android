import re

from checks.repo import git

_RELEASE_TAG = re.compile(r"refs/tags/(?:preview-[0-9]+|v[0-9].*)")


def nearest(repo, commit):
    listed = git(repo.root, "for-each-ref", "--merged=" + commit, "--format=%(refname)", "refs/tags")
    distance = {ref: int(git(repo.root, "rev-list", "--count", "%s..%s" % (ref, commit)))
                for ref in listed.decode("utf-8").split("\n") if _RELEASE_TAG.fullmatch(ref)}
    closest = min(distance.values(), default=None)
    return [ref for ref, commits in distance.items() if commits == closest]
