W=$1; for n in old new; do echo "@@L2-$n"; $W/$n/p $n learn2; done

for n in old new; do $W/$n/p $n prefix > $n.prefix & done; wait
python3 $2/tests/red288/pd.py old.prefix new.prefix
