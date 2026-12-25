"""Compare the packed index to exhaustive scoring in a disposable JVM build."""
from pathlib import Path
import runpy
import tempfile

here = Path(__file__).resolve().parent
suite = runpy.run_path(str(here.parent / "scripts/verify_v3_audit.py"))
run = suite["run"]
with tempfile.TemporaryDirectory() as tmp:
    work = Path(tmp)
    suite["prepare_java"](work)
    decoder = work / "GlideDecoder.java"
    src = decoder.read_text()
    start = src.index("    public List<String> decodeGlide(float[] traceX, float[] traceY, int count,")
    end = src.index("    private void scoreGlideEntry", start)
    reference = src[start:end].replace("decodeGlide(", "decodeGlideLinear(")
    select = "snap.glide.select(first, ends, swipeArc, bits);"
    if reference.count(select) != 1:
        raise RuntimeError("Update the exhaustive reference decoder")
    reference = reference.replace(select, "for(int n=0;n<bucket.size();n++) bits[n>>>6]|=1L<<(n&63);")
    # Score the full path in the reference implementation, with no partial-distance pruning.
    scoring = src[end:src.index("    private static int nearestKey",end)]
    # Keep resampling independent of both the production bound and the
    # public-template cache. Moving shape generation below the bound
    # must not drop it when we remove pruning from the reference code.
    shape = "        float[] txy=work.shape(e,snap,shortlisted);"
    if scoring.count(shape) != 1:
        raise RuntimeError("Update the uncached template reference")
    scoring = (scoring[:scoring.index("        float ceiling=")] +
               "        float[] txy=work.shape(e,snap,false);\n" +
               scoring[scoring.index("        for (int k = 0; k < K; k++)"):])
    scoring = scoring.replace("            if ((k & 3)==3 && shapeSum>ceiling) return;","")
    if "ceiling" in scoring:
        raise RuntimeError("Reference must not prune")
    reference = (reference+scoring).replace("scoreGlideEntry(", "scoreExhaustive(")
    decoder.write_text(src[:end]+reference+src[end:])
    cp = "out:"+suite["ANDROID_JAR"]
    run([suite["JAVAC"],"--release","11","-cp",cp,"-d","out",str(decoder),str(here/"SwipeCheck.java")],work)
    for mask,layout in [(1,0),(3,2),(63,1),(511,2)]:
        print(run([suite["JAVA"],"-Xmx768m","-Dmask="+str(mask),"-cp",cp,
                   "com.zinwa.p26touch.SwipeCheck",str(layout)],work).strip())
