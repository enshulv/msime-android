W=$1; R=$2
for n in old new; do $W/$n/p $n prefix > $n.prefix & done; wait
python3 $R/tests/red288/pd.py old.prefix new.prefix
