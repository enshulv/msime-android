import driver
from cases import case


def search(session):
    session.device.become_root()
    session.device.shell(f"am start -W -f 0x10008000 -n {driver.SETTINGS}")
    session.device.shell("sleep 2")
    session._tap_node(session.find(driver.ID + "settings_search"))
    session.device.shell("sleep 2")
    session.type_keys(list("louqiao"))
    session.device.shell("sleep 1")
    session.tap_key("space")
    session.device.shell("sleep 2")
    session.shot("results")
    for node in session.dump().iter("node"):
        if "漏敲" in (node.get("text") or "") and node.get("resource-id") != driver.ID + "settings_search":
            session._tap_node(node)
            session.device.shell("sleep 3")
            session.shot("opened")
            break
    else:
        print("NOTE advanced item not listed", flush=True)


CASES = [case("search-advanced", ("call", search))]
