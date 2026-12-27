#!/usr/bin/env bash
# Kullanim: N=2 bench/ab.sh "senaryo1 senaryo2" <A.jar> <B.jar> [ortak JVM ayarlari]   (AARGS / BARGS: yalnizca birine verilecek ayarlar)
# A ve B'yi donusumlu calistirir; makine hizi zamanla oynadigi icin yalnizca ayni cifti karsilastirir.
cd "$(dirname "$0")/.."; export LC_ALL=C; SC=$1; A=$2; B=$3; shift 3
one() { local o; o=$(S=$1 bench/bench.sh "$2-$1" "$3" "${@:4}"); echo "$o" >> run/ab.log
  echo "$o" | awk '/Sprint completed/{for(i=1;i<=NF;i++)if($i=="ms"){v=$(i-1); if(min==""||v<min)min=v}} /^CPU/{c=$2} /^GC/{g=$0} END{printf "%s|%s|%s\n",min,c,g}'; }
for s in $SC; do for n in $(seq "${N:-2}"); do
  # Cift turlarda once B calisir: ikinci kosu hep daha yavassa bu fark B'ye yazilmasin
  if [ $((n%2)) = 1 ]; then a=$(one $s A $A ${AARGS:-} "$@"); b=$(one $s B $B ${BARGS:-} "$@"); else b=$(one $s B $B ${BARGS:-} "$@"); a=$(one $s A $A ${AARGS:-} "$@"); fi
  awk -v a="$a" -v b="$b" -v s=$s 'BEGIN{split(a,x,"|");split(b,y,"|"); if(x[1]==""||y[1]==""){print s": KOSU BASARISIZ  "a"  "b;exit}
   printf "%-9s tick %6.2f -> %6.2f ms (%+.1f%%)  cpu %6.2f -> %6.2f (%+.1f%%)\n   A %s\n   B %s\n",s,x[1],y[1],(y[1]/x[1]-1)*100,x[2],y[2],(y[2]/x[2]-1)*100,x[3],y[3]}'
done; done
