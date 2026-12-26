import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import driver  # noqa: E402

KEYBOARD = driver.PACKAGE + "/.UnderTest"


def node(cls="android.widget.TextView", text="", desc="", bounds="[0,0][100,100]"):
    return (f'<node package="{driver.PACKAGE}" class="{cls}" text="{text}" content-desc="{desc}" '
            f'resource-id="" bounds="{bounds}" />')


def window(*nodes):
    return "<window><hierarchy>" + "".join(nodes) + "</hierarchy></window>"


class DictionaryPage:
    def __init__(self):
        self.current = KEYBOARD
        self.typed = {}
        self.focus = None
        self.dialog = False
        self.saved = None
        self.typed_with = []

    def shell(self, command, **_):
        if command == "ime list -a -s":
            return KEYBOARD + "\nother/.Keyboard\n"
        if command.startswith("ime set") or command.startswith("ime enable"):
            self.current = command.split("ime set ")[1].split(";")[0]
        if command.startswith("input tap"):
            self.tapped(int(command.split()[2]), int(command.split()[3]))
        if command.startswith("input text"):
            self.typed[self.focus] = command.split()[2]
            self.typed_with.append(self.current)
        return ""

    def tapped(self, x, y):
        if y == 550:
            self.dialog = True
        elif y in (50, 150, 250):
            self.focus = y // 100
        elif y == 350:
            self.saved = (self.typed[1], self.typed[0])
            self.dialog = False

    def page(self):
        rows = [node(text="用户词库与快捷短语"), node(text="快捷短语"),
                node(desc="新增词条", bounds="[0,500][100,600]")]
        if self.saved:
            rows.append(node(text=f"{self.saved[1]}   [{self.saved[0]}]   ×1"))
        windows = [window(*rows, node("android.widget.EditText", text="搜索"))]
        if self.dialog:
            fields = [node("android.widget.EditText", text=self.typed.get(i, ""),
                           bounds=f"[0,{i * 100}][100,{(i + 1) * 100}]") for i in range(3)]
            windows.append(window(node(text="新增词条"), *fields, node(text="保存", bounds="[0,300][100,400]")))
        return "<displays>" + "".join(windows) + "</displays>"


class Session(driver.Session):
    def __init__(self, page):
        self.device = page
        self.shots = []
        self.ime = KEYBOARD

    def dump(self):
        return driver.ET.fromstring(self.device.page())

    def menu_item(self, text):
        self.opened = text

    def shot(self, name):
        self.shots.append(name)


class AddingAPhrase(unittest.TestCase):
    def test_code_and_text_go_into_their_fields_with_another_keyboard_and_are_saved(self):
        page = DictionaryPage()

        Session(page).add_phrase("bvbq", "phrasehello")

        self.assertEqual(("bvbq", "phrasehello"), page.saved)
        self.assertEqual(["other/.Keyboard"] * 2, page.typed_with)
        self.assertEqual(KEYBOARD, page.current.split(";")[0])


if __name__ == "__main__":
    unittest.main()
