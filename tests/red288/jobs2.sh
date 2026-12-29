W=$1; R=$2
for n in old new; do $W/$n/p $n cases > $n.cases & done; wait
echo "@@CASES-OLD"; cat old.cases; echo "@@CASES-NEW"; cat new.cases
