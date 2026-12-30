"""One pinned ELF input. No path lookup, no in-place writes, no source names logged."""
import hashlib, re, struct, sys
from pathlib import Path
PIN='1f43a5a49c557939dece50e280644b88fc1a577c5045685db94b7f8933a4c896'
WIDTH=59
PUBLIC=b'./'+b'hex_source'.ljust(WIDTH-3,b'_')+b'/'
def require(ok):
    if not ok: raise ValueError('Unexpected input or layout')
def digest(b):return hashlib.sha256(b).hexdigest()
def transform(b):
    require(digest(b)==PIN and b[:6]==b'\x7fELF\x02\x01' and len(PUBLIC)==WIDTH)
    h=struct.unpack_from('<16sHHIQQQIHHHHHH',b)
    require(h[1:3]==(3,183) and h[9]==56 and h[11]==64)
    sh=[struct.unpack_from('<IIQQQQIIQQ',b,h[6]+64*i) for i in range(h[12])]
    names=b[sh[h[13]][4]:]
    row,=[s for s in sh if names[s[0]:].startswith(b'.rodata\0')]
    require(row[1]==1 and row[2]==0x32 and row[9]==0)
    lo,size=row[4:6]
    ph=[struct.unpack_from('<IIQQQQQQ',b,h[5]+56*i) for i in range(h[10])]
    require([p[1] for p in ph if p[0]==1 and p[2]<lo+size and lo<p[2]+p[5]]==[4])
    found=[m.start() for m in re.finditer(b'/Users/',b)]
    require(len(found)==236)
    prefix=b[found[0]:found[0]+WIDTH]
    require(prefix.endswith(b'/') and b'\0' not in prefix)
    out=bytearray(b)
    for i in found:
        j=b.index(b'\0',i)
        require(lo<=i<j<lo+size and b[i-1]==0 and b[i:i+WIDTH]==prefix)
        suffix=b[i+WIDTH:j]
        require(re.fullmatch(rb'(work/(onnxruntime|include)|dep-work/(re2|abseil_cpp|protobuf))/[A-Za-z0-9_./+-]+\.(cc|h|inc)',suffix))
        out[i:i+WIDTH]=PUBLIC
    require(bytes(out).replace(PUBLIC,prefix)==b and b'/Users/' not in out)
    return bytes(out)
if __name__=='__main__':
    src,dst=map(Path,sys.argv[1:])
    fresh=transform(src.read_bytes())
    with dst.open('xb') as f:f.write(fresh)
    print('source SHA256',PIN,'output SHA256',digest(fresh))
