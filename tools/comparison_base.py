#!/usr/bin/env python3
import os
import subprocess


def commit(revision):
    found = subprocess.run(["git", "rev-parse", "--verify", "--quiet", revision + "^{commit}"], capture_output=True)
    return "" if found.returncode else found.stdout.decode().strip()


def pick(pull_request_base, pull_request_head, before):
    if not pull_request_base:
        return before if before and commit(before) else "origin/main"
    if pull_request_head and commit("HEAD^2") == pull_request_head:
        return commit("HEAD^1")
    return pull_request_base


if __name__ == "__main__":
    print("BASE=" + pick(*(os.environ.get(name, "") for name in ("PR_BASE", "PR_HEAD", "BEFORE"))))
