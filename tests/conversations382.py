"""Small hand-authored smoke test. Keep both turns of each exchange together."""
import csv, sys, tempfile, re, unicodedata
from pathlib import Path
import check381

root=Path(__file__).resolve().parents[1]
langs="fr en tr de es it zh ko ja".split()
words=re.compile(r"[^\W\d_]+(?:['-][^\W\d_]+)*")
chars=re.compile('[一-鿿ぁ-ヿ]')
def write(directory):
    with (root/'tests/conversations382.tsv').open() as f:
        rows=list(csv.DictReader(f,delimiter='\t'))
    assert len(rows)==12 and list(rows[0])==langs
    for code in langs:
        with (directory/('blind_'+code+'.tsv')).open('w') as stream:
            for row in rows:
                turns=row[code].split('|')
                assert len(turns)==2
                for text in turns:
                    tokens=(chars if code in ('zh','ja') else words).findall(
                        unicodedata.normalize("NFC",text.lower()))
                    for i in range(1,len(tokens)):
                        print(tokens[i-2] if i>1 else '',tokens[i-1],tokens[i],
                              ' '.join(tokens[max(0,i-8):i]),file=stream,sep='\t')
if __name__=='__main__':
    with tempfile.TemporaryDirectory() as work:
        out=Path(work)
        write(out)
        result=check381.compare(Path(sys.argv[1]).resolve(),root,None,out,True)
        assert len(result)==18
        with Path(sys.argv[2]).open('w') as f:
            writer=csv.writer(f,lineterminator='\n')
            writer.writerow('profile mode lang series n first_381 first_382 trio_381 trio_382 new_hits lost_hits'.split())
            for row in result:
                row[3]='conversation'
                writer.writerow(row)
        assert all(r[6]>=r[5] and r[8]>=r[7] for r in result)
