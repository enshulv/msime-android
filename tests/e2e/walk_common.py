import driver


def note(label):
    def run(session):
        state = session.result() or {}
        print(f"NOTE {label}: committed={state.get('committed')!r} preedit={state.get('preedit')!r} "
              f"actions={state.get('actions')!r}", flush=True)
    return ("call", run)


def every(keys, label, step=4):
    def run(session):
        for at in range(0, len(keys), step):
            session.type_keys(list(keys[at:at + step]))
            session.shot(f"{label}-{at + len(keys[at:at + step]):02d}")
    return ("call", run)


def pick(word):
    def run(session):
        strip = session.find(driver.ID + "candidate_view")
        listed = []
        for node in (strip.iter("node") if strip is not None else []):
            if node is strip:
                continue
            label = node.get("content-desc") or node.get("text") or ""
            listed.append(label)
            if word == label or word in label.replace("，", " ").split():
                print(f"BAR {word}: {listed}", flush=True)
                session._tap_node(node)
                return
        print(f"BAR {word}: not found in {listed}", flush=True)
    return ("call", run)


def hold(name, label, seconds=0.6):
    def run(session):
        session.hold(driver.keyboard.center(session.key_rect(name)), shot=label, seconds=seconds)
    return ("call", run)


def swipe(name, direction, distance):
    return ("call", lambda session: session.swipe_key(name, direction, distance))


def layout(name):
    return ("layout", name)


def t(text):
    return ("type", text)


def shot(name):
    return ("shot", name)


def key(name):
    return ("key", name)


def toolbar(name):
    return ("toolbar", name)


WAIT = ("shell", "sleep 1")
