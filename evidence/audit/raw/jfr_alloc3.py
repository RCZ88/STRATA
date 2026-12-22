import subprocess, re, collections
JFR="/home/z/my-project/tools/jdk-21.0.13.1+2/bin/jfr"
out=subprocess.run([JFR,"print","--stack-depth","32","--events","jdk.ObjectAllocationSample","c5_stress_5min.jfr"],capture_output=True,text=True).stdout
mult={'B':1,'kB':1e3,'MB':1e6,'GB':1e9}
bylong=collections.Counter(); tot=0
blocks=out.split("jdk.ObjectAllocationSample {")[1:]
for b in blocks:
    w=re.search(r"weight = ([0-9.]+) (B|kB|MB|GB)",b)
    if not w: continue
    val=float(w.group(1))*mult[w.group(2)]; tot+=val
    st=b.split("stackTrace = [",1)
    frames=re.findall(r"^\s+([a-zA-Z0-9_.$]+\.[a-zA-Z0-9_$]+\(\S*\))",st[1],re.M) if len(st)>1 else []
    bf=next((f for f in frames if f.startswith("bf.")),None)
    key=bf or (frames[0] if frames else "?")
    bylong[key]+=val
    if len(frames)>1 and frames[0].startswith("java.lang.Long.valueOf"): 
        pass
print(f"TOTAL {tot/1e6:.0f} MB; top bf.* sites:")
for s,c in bylong.most_common(14): print(f"  {c/1e6:8.1f} MB  {s}")
# Long.valueOf callers
out2=out
callers=collections.Counter()
for b in blocks:
    w=re.search(r"weight = ([0-9.]+) (B|kB|MB|GB)",b)
    st=b.split("stackTrace = [",1)
    frames=re.findall(r"^\s+([a-zA-Z0-9_.$]+\.[a-zA-Z0-9_$]+\(\S*\))",st[1],re.M) if len(st)>1 else []
    if frames and frames[0].startswith("java.lang.Long.valueOf"):
        val=float(w.group(1))*mult[w.group(2)]
        nxt=next((f for f in frames[1:] if f.startswith("bf.")),None)
        callers[nxt or (frames[1] if len(frames)>1 else '?')]+=val
print("\nLong.valueOf CALLERS (boxing sources):")
for s,c in callers.most_common(8): print(f"  {c/1e6:8.1f} MB  {s}")
