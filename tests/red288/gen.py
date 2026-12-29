import random, io, sys
C = {}
def add(cat, cfg, block):
    for line in block.strip().splitlines():
        k, t = line.rsplit(' ', 1)
        C.setdefault((cat, cfg), []).append((k.replace(' ', ''), t))
abbr = """
zhong guo r 中国人
wo m j t 我们今天
bei j sh 北京市
zh h r m g h g 中华人民共和国
xie x n 谢谢你
sheng r k l 生日快乐
m t jian 明天见
xin n kuai l 新年快乐
gong x fa c 恭喜发财
shou j h 手机号
yin h k 银行卡
shen f z 身份证
dian h h m 电话号码
wo zh d l 我知道了
mei g x 没关系
bu k q 不客气
zen m b 怎么办
wei sh m 为什么
shang h sh 上海市
da x sh 大学生
"""
mixed = """
wo jin t bu qu shang ban 我今天不去上班
ni zen m hai mei lai 你怎么还没来
zhe g wen ti hen nan 这个问题很难
wo men mt jian mian ba 我们明天见面吧
ta sh wo de peng you 他是我的朋友
ni zai n li 你在哪里
wo xiang ch huo guo 我想吃火锅
bang wo na yi x kuai di 帮我拿一下快递
xian zai j dian le 现在几点了
wan sh yi qi chi fan 晚上一起吃饭
xia b hou qu nar 下班后去哪
qing ni fa g wo 请你发给我
zhe j yi fu duo sh qian 这件衣服多少钱
wo y jing dao jia le 我已经到家了
ming tian xia w kai hui 明天下午开会
ni ch fan le ma 你吃饭了吗
wo b zhi dao a 我不知道啊
hui y shi zai ji lou 会议室在几楼
lao b rang wo jia ban 老板让我加班
hao de mei wen t 好的没问题
wo zai lu sh le 我在路上了
ta men d zai deng ni 他们都在等你
dao le g wo shuo 到了跟我说
zhou m you kong ma 周末有空吗
mai d shui guo hui lai 买点水果回来
"""
names = """
zhang wei m 张伟明
li xiao l 李小龙
wang jian guo 王建国
chen d ming 陈大明
liu de h 刘德华
zhou jie l 周杰伦
ma h teng 马化腾
lei j un 雷军
ren zh fei 任正非
deng z qi 邓紫棋
shen zh shi 深圳市
guang zh shi 广州市
hang zh xi hu 杭州西湖
cheng d shi 成都市
nan j lu 南京路
hu he h te 呼和浩特
wu l mu qi 乌鲁木齐
qi q ha er 齐齐哈尔
shi j zhuang 石家庄
zhang j jie 张家界
qin h dao 秦皇岛
lian y gang 连云港
xi sh ban na 西双版纳
ha er b shi 哈尔滨市
wo zai shen zh deng ni 我在深圳等你
"""
english = """
wo zai yong wechat 我在用wechat
da kai wifi 打开wifi
xia zai app 下载app
fa wo email 发我email
kan youtube 看youtube
wo mai le iphone 我买了iphone
yong chatgpt xie 用chatgpt写
shang github kan 上github看
zhuang windows 装windows
wo de macbook huai le 我的macbook坏了
kai vpn ba 开vpn吧
da nba bi sai 打nba比赛
kan netflix 看netflix
wo yong android 我用android
deepseek deepseek
github github
spotify spotify
typescript typescript
kubernetes kubernetes
javascript javascript
facebook facebook
instagram instagram
photoshop photoshop
playstation playstation
starbucks starbucks
bluetooth bluetooth
ok mei wen ti ok没问题
zhe ge bug hen nan 这个bug很难
wo men kai zoom hui yi 我们开zoom会议
fa ge ppt gei wo 发个ppt给我
"""
urls = """
wwwbaiducom www.baidu.com
wwwtaobaocom www.taobao.com
githubcom github.com
wwwqqcom www.qq.com
zhihucom zhihu.com
bilibilicom bilibili.com
httpswwwbaiducom https://www.baidu.com
weibocom weibo.com
jdcomshouji jd.com
alipaycom alipay.com
xiaomicn xiaomi.cn
tsinghuaeducn tsinghua.edu.cn
nankaieducn nankai.edu.cn
mybankcncom mybankcn.com
supportmsime support@msime
hotmailcom hotmail.com
outlookcom outlook.com
hanyudacn hanyuda.cn
"""
apos = """
xi'an shi 西安市
xi'an d shi 西安大师
pi'ao de hen 皮袄的很
fang'an b xing 方案不行
nv'er h kan 女儿好看
tian'an m guang ch 天安门广场
ni'hao m 你好吗
wo'men qu n li 我们去哪里
zhe'ge b dui 这个不对
jin'tian t qi 今天天气
hai'ou zh lai 海鸥之来
ping'an j le 平安极了
ji'e l si le 饥饿了死了
dang'an g li 档案管理
qin'ai d ni 亲爱的你
shen'ao d wen ti 深奥的问题
en'ai f qi 恩爱夫妻
bei'ai d ge 悲哀的歌
hao'a m wen ti 好啊没问题
wo'ai b jing 我爱北京
"""
caps = """
Zhang Wei m 张伟明
NiHaoM 你好吗
wo zai BJ deng ni 我在BJ等你
IPhone d dian chi IPhone的电池
WoMenQunaLi 我们去哪里
kan NBA b sai 看NBA比赛
yong APP d ka 用APP打卡
fa PPT g wo 发PPT给我
OK m wen ti OK没问题
Shenzhshi 深圳市
Beijsh 北京市
GitHubcom GitHubcom
DeepSeek DeepSeek
MacBook MacBook
YouTube YouTube
VIPhuiyuan VIP会员
CEOlaile CEO来了
KTVchangge KTV唱歌
Tianqzhenh 天气真好
WiFimima WiFi密码
"""
fuzzyb = """
zong guo r 中国人
si jian b duo le 时间不多了
wo men zao d zou 我们早点走
ni sen me s hou lai 你什么时候来
zhe ge si q hen nan 这个事情很难
lan p you 男朋友
hui lan de d fang 湖南的地方
cen me ban a 怎么办啊
sang ban ch dao le 上班迟到了
wo zi dao l 我知道了
ta zai xue xiao s ke 他在学校上课
qin kuang bu hao 情况不好
jin tian tian q zen hao 今天天气真好
sen fen z 身份证
chi fan l ma 吃饭了吗
qing wen zai n li 请问在哪里
wan sang jian mian ba 晚上见面吧
xian zai zou b 现在走吧
suo yi b xing 所以不行
wo men yi q qu 我们一起去
"""
clean = """
jin tian de hui yi gai dao xia wu san dian 今天的会议改到下午三点
wo jue de zhe ge fang an bu cuo 我觉得这个方案不错
ni men xian chi bu yong deng wo 你们先吃不用等我
ming tian zao shang jiu dian jian 明天早上九点见
qing ba wen jian fa gei wo 请把文件发给我
"""
tails = """
wo men zh 我们这
jin tian xia w 今天下午
ni hao zh 你好
qing wen zh ge 请问这个
wo xiang q 我想去
zai jian m tian 再见明天
bu hao yi s 不好意思
zen me hui sh 怎么回事
hao xiang sh 好像是
dui bu q 对不起
mei guan x 没关系
xin ku l 辛苦了
wo ai n 我爱你
xie xie n 谢谢你
ma shang d 马上到
deng yi x 等一下
wo zhi dao l 我知道了
hao jiu bu j 好久不见
tai hao l 太好了
wei shen m 为什么
"""
add('abbr','default',abbr); add('mixed','default',mixed); add('names','default',names)
add('english','default',english); add('url','default',urls); add('apos','default',apos); add('caps','default',caps)
add('fuzzy-mixed','fuzzy',mixed); add('fuzzy-zcs','fuzzy',fuzzyb); add('clean','default',clean); add('tails','default',tails)
for c in ('nomodel','noneighbor','noomit','allomit','nojianpin'):
    add('mixed-'+c,c,mixed); add('names-'+c,c,names)
add('english-nomodel','nomodel',english); add('abbr-nomodel','nomodel',abbr)
for c in ('shuangpin','nine','wubi'): add('scheme-'+c,c,mixed)
# colloquial short forms: long inputs with one syllable abbreviated, from the repo's sentences
r = random.Random(288)
lines=[l.rstrip('\n').split('\t') for l in open('../typing/sentences.tsv',encoding='utf-8')]
import json
P=set(open('syl.txt').read().split())
def cut(s):
    best={0:[]}
    for i in range(1,len(s)+1):
        for j in range(max(0,i-6),i):
            if j in best and s[j:i] in P:
                c=best[j]+[s[j:i]]
                if i not in best or len(c)<len(best[i]): best[i]=c
    return best.get(len(s))
for l in lines:
    if len(l)<2: continue
    c=cut(l[0])
    if not c or len(c)!=len(l[1]) or len(c)<4: continue
    for n in (1,2):
        at=set(r.sample(range(len(c)),n))
        k=''.join((x[:2] if x[:2] in('zh','ch','sh') and r.random()<.3 else x[0]) if i in at and x[0] not in 'aeo' else x for i,x in enumerate(c))
        C.setdefault(('sent-%d'%n,'default'),[]).append((k,l[1]))
with open('cases.tsv','w',encoding='utf-8',newline='\n') as f:
    for (cat,cfg),v in C.items():
        for k,t in v: f.write('\t'.join((cat,cfg,k,t))+'\n')
print({k:len(v) for k,v in C.items()})
