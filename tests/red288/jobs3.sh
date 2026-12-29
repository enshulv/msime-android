W=$1; R=$2
for n in old new; do $W/$n/p $n prefix > $n.prefix & done; wait
diff old.prefix new.prefix | grep '^[<>]' > pd; echo "@@PREFIX lines $(wc -l < new.prefix) changed $(grep -c '^>' pd)"; head -c 900000 pd
for k in 1 2 3; do for n in old new; do echo "@@PERF-$n-$k"; timeout 400 $W/$n/p $n perf; done; done
