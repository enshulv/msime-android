import sys, time
from lib import *

boot()
use_ref()
field()
shot("first")
print(texts(dump("first")))
ime_frame()
for i in range(4):
    if not click_text("^(同意|同意并继续|同意并使用|我同意|知道了|开始使用|跳过|以后再说|暂不|下次再说)"):
        break
    time.sleep(4)
    shot("dialog%d" % i)
    print(texts(dump("dialog%d" % i)))
field()
shot("kb")
ime_frame()
sh("dumpsys input_method | grep -E 'mInputShown|mCurMethodId|mCurId|SubtypeId'")
print("entry", entry())
