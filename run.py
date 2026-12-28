import sys, time
from lib import *

which = sys.argv[1]
boot()
sh("ime list -a -s")
if which == "gboard":
    use_gboard()
else:
    install_sogou()
field()
shot("first")
print(texts(dump("first")))
ime_frame()
for i in range(3):
    # first run dialogs of the IME
    if not click_text("^(同意|同意并继续|同意并使用|我同意|知道了|开始使用|跳过|以后再说|暂不)"):
        break
    time.sleep(3)
    shot("dialog%d" % i)
    print(texts(dump("dialog%d" % i)))
field()
shot("kb")
ime_frame()
w = 1080
for x, y in [(540, 1900)]:
    pass
