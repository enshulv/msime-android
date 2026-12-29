exec(open('gen.py',encoding='utf-8').read().split("with open('cases.tsv'")[0])
C={}
run3="""
wo men m t j m 我们明天见面
ni men x ch f 你们先吃饭
jin tian w sh b h j 今天晚上不回家
ming tian z sh j d 明天早上九点
zhe ge w t b d 这个问题不大
wo zai l sh d ch 我在路上堵车
wan shang y q ch f 晚上一起吃饭
xia wu k h l 下午开会了
ta men d z d n 他们都在等你
wo jue de h x b c 我觉得好像不错
xian zai j d l 现在几点了
zhou mo q n l w 周末去哪里玩
ni hao h y r sh n 你好很有认识你
ma shang j d l 马上就到了
dao jia g n sh 到家告诉你说
bu hao y s w d l 不好意思我到了
mei guan x m m l 没关系慢慢来
xie xie n d b zh 谢谢你的帮助
gong zuo t m l 工作太忙了
zhong guo r m y h 中国人民银行
bei jing d x 北京大学
qing hua d x x sh 清华大学学生
shang hai j t d x 上海交通大学
ren min d b d h 人民代表大会
zhong guo g ch d 中国共产党
she hui zh y h x j zh g 社会主义核心价值观
gao kao zh y t b 高考志愿填报
shen fen zh h m 身份证号码
sheng ri k l a 生日快乐啊
xin nian k l w sh r y 新年快乐万事如意
yi lu p a 一路平安
hao jiu b j l 好久不见了
"""
add('run3','default',run3); add('run3-nomodel','nomodel',run3)
names2="""
zhang w qian 张雯倩
li m hua 李明华
wang x yu 王晓宇
liu j wei 刘建伟
chen j jie 陈俊杰
yang c zi 杨采子
zhao l ying 赵丽颖
huang x ming 黄晓明
zhou x chi 周星驰
wu y fan 吴亦凡
xu z mo 徐志摩
sun w kong 孙悟空
hu g hua 胡国华
lin d yu 林黛玉
gao y yuan 高圆圆
guo j ming 郭敬明
he j ling 贺锦玲
luo y hao 罗永浩
xie n na 谢娜娜
song h ping 宋和平
tang b hu 唐伯虎
han h mei 韩红梅
deng x ping 邓小平
feng x gang 冯小刚
ma d hua 马德华
"""
add('name-mid','default',names2); add('name-mid-nomodel','nomodel',names2)
r=random.Random(77)
for l in lines:
    if len(l)<2: continue
    c=cut(l[0])
    if not c or len(c)!=len(l[1]) or len(c)<5: continue
    def ab(at): return ''.join(x[0] if i in at and x[0] not in 'aeo' else x for i,x in enumerate(c))
    C.setdefault(('tail-initials','default'),[]).append((ab(set(range(2,len(c)))),l[1]))
    C.setdefault(('half','default'),[]).append((ab(set(range(len(c)//2+1,len(c)))),l[1]))
    C.setdefault(('head-initials','default'),[]).append((ab({0,1,2}),l[1]))
    s=r.randrange(1,len(c)-2); C.setdefault(('mid3','default'),[]).append((ab({s,s+1,s+2}),l[1]))
    C.setdefault(('alternate','default'),[]).append((ab(set(range(1,len(c),2))),l[1]))
    C.setdefault(('clean-full','default'),[]).append((''.join(c),l[1]))
with open('cases.tsv','w',encoding='utf-8',newline='\n') as f:
    for (cat,cfg),v in C.items():
        for k,t in v: f.write('\t'.join((cat,cfg,k,t))+'\n')
print({k:len(v) for k,v in C.items()})
