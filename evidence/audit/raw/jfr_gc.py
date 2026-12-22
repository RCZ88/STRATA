import subprocess, re, collections
JFR="/home/z/my-project/tools/jdk-21.0.13.1+2/bin/jfr"
out=subprocess.run([JFR,"print","--events","jdk.GarbageCollection,jdk.GCPhasePause","c5_stress_5min.jfr"],capture_output=True,text=True).stdout
gcs=re.findall(r"jdk.GarbageCollection \{\s+startTime = [\d:.]+\s+duration = ([0-9.]+) ms",out)
tot=sum(float(g) for g in gcs)
print(f"GC EVENTS: {len(gcs)} | total pause {tot:.0f} ms over 318s | longest {max(map(float,gcs),default=0):.1f} ms")
paus=re.findall(r"duration = ([0-9.]+) ms",out.split("jdk.GCPhasePause")[1]) if "jdk.GCPhasePause" in out else []
# hot methods
out2=subprocess.run([JFR,"print","--stack-depth","16","--events","jdk.ExecutionSample","c5_stress_5min.jfr"],capture_output=True,text=True).stdout
frames=re.findall(r"^\s+([a-zA-Z0-9_.$]+\.[a-zA-Z0-9_$]+\(\S*\)) line:",out2,re.M)
hot=collections.Counter(frames)
print("\nHOTTEST METHODS (self, sampled):")
for s,c in hot.most_common(12): print(f"  {c:5d} samples  {s}")
