#!/system/bin/sh
# 在设备上执行：切到本应用键盘，一见词库目录出现就切走。用法：sh install_switch.sh <本应用键盘> <系统键盘> <词库目录>
# 由脚本推上设备跑：从电脑一条条发命令赶不上装载，多层引号又容易写错。
ours=$1
system=$2
dict=$3
ime set "$ours" || exit 1
n=0
while [ ! -d "$dict" ] && [ "$n" -lt 1500 ]; do
    n=$((n + 1))
    sleep 0.01
done
echo "waited=$n"
echo "seen=$(ls -a "$dict" 2>/dev/null | tr '\n' ' ')"
ime set "$system" || exit 1
echo "after=$(ls -a "$dict" 2>/dev/null | tr '\n' ' ')"
