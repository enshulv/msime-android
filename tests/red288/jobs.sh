W=$1; R=$2
for n in old new; do $W/$n/p $n cases > $n.cases & $W/$n/p $n learn > $n.learn & done; wait
for i in 1 2 3; do timeout 200 $W/new/p new$i cache $i 150 > new.cache$i & done; timeout 200 $W/old/p old cache 1 150 > old.cache1 & wait
echo "@@CASES-OLD"; cat old.cases; echo "@@CASES-NEW"; cat new.cases; echo "@@LEARN-OLD"; cat old.learn; echo "@@LEARN-NEW"; cat new.learn; echo "@@CACHE-NEW"; cat new.cache*; echo "@@CACHE-OLD"; cat old.cache1
for n in old new; do echo "@@PERF-$n"; timeout 400 $W/$n/p $n perf; done
