#!/usr/bin/env python3
"""Re-render twice; verify hashes, inventory, provenance, review freshness.
Only writes inside Desain/. No network, installation, root-note edits or app run.
"""
from pathlib import Path
import hashlib, json, subprocess, sys

ROOT=Path(__file__).resolve().parents[1]
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def snapshot():
    return {str(p.relative_to(ROOT)):sha(p) for p in sorted(ROOT.rglob('*')) if p.is_file() and p.name!='determinism.json' and '__pycache__' not in p.parts}

def main():
    env_script=ROOT/'scripts/render_sahaya.py'
    runs=[]
    for _ in range(2):
        run=subprocess.run([sys.executable,str(env_script)],cwd=ROOT,capture_output=True,text=True,check=True)
        runs.append({'snapshot':snapshot(),'stdout':run.stdout})
    a,b=[r['snapshot'] for r in runs]
    assert a==b, {'nondeterministic':sorted(k for k in set(a)|set(b) if a.get(k)!=b.get(k))}
    m=json.loads((ROOT/'manifest.json').read_text())
    for item in m['outputs']:
        assert sha(ROOT/item['path'])==item['sha256'],('manifest hash mismatch',item['path'])
    svg=sorted((ROOT/'Aset').glob('[0-9][0-9]-*.svg'))
    png=sorted((ROOT/'Aset').glob('[0-9][0-9]-*.png'))
    assert len(svg)==5 and len(png)==6
    assert len(list((ROOT/'scripts').glob('*.py')))==2
    expected=['01-personalisasi','02-persiapan','03-sesi-aktif','04-tempat-rehat','05-kontribusi']
    assert [p.stem for p in svg]==expected
    assert [p.stem for p in png]==['00-ringkasan-ui']+expected
    review=json.loads((ROOT/'visual-review.json').read_text())
    assert review['result']=='PASS'
    for item in review['reviewed_assets']:
        assert sha(ROOT/item['path'])==item['sha256'],('visual review is stale: inspect again',item['path'])
    assert len(review['reviewed_assets'])==11
    for f in m['fonts']:assert sha(Path(f['path']))==f['sha256']
    assert sha(ROOT/'Aset/referensi-gojek.png')==m['input']['sha256']
    note=(ROOT/'01 Desain UI.md').read_text()
    for link in ['00 Mulai di Sini','05 SAHAYA - Brief Tim','06 SAHAYA - MVP dan Validasi']:assert '[['+link+']]' in note
    for p in png:assert '![[Desain/Aset/'+p.name+']]' in note
    # Embeds resolve against the vault, independent of note-relative resolution.
    for p in png:assert (ROOT.parent/'Desain'/'Aset'/p.name).exists()
    v=json.loads((ROOT/'validation.json').read_text())['summary']
    report={'result':'PASS','renders':2,'all_bytes_identical':True,'compared_file_count':len(a),'compared_files':sorted(a),'paired_screen_count':len(svg),'png_screen_count':5,'svg_count':len(svg),'contact_sheet_count':1,'copied_reference_count':1,'authoring_script_count':1,'verification_script_count':1,'source_scripts_total':2,'manifest_entries_hash_verified':len(m['outputs']),'reviewed_assets_hash_verified':len(review['reviewed_assets']),'font_hashes_verified':len(m['fonts']),'reference_sha256':m['input']['sha256'],'obsidian_png_embeds_resolved':len(png),'static_validation':v,'scope':'Same local environment; excludes determinism.json itself and Python cache. No native app execution.'}
    (ROOT/'determinism.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps(report,ensure_ascii=False,indent=2))
if __name__=='__main__':main()
