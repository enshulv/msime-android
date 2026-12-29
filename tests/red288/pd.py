import sys,collections
o,n=[[l.rstrip('\n').split('\t') for l in open(f,encoding='utf-8',errors='replace')] for f in sys.argv[1:3]]
c=collections.Counter(); t=collections.Counter(); ex=collections.defaultdict(list)
for a,b in zip(o,n):
    if len(a)<7 or len(b)<7: continue
    k=(a[1],a[2]); t[k]+=1
    if a[5]!=b[5] or a[6]!=b[6]:
        full=a[3]==a[4]; c[k+('end' if full else 'mid',)]+=1; ex[k].append(a[4]+' '+a[5]+'['+a[6]+'] -> '+b[5]+'['+b[6]+']')
print(dict(t)); print(dict(c))
for k,v in ex.items(): print(k); print('\n'.join('  '+x for x in v[:60]))
