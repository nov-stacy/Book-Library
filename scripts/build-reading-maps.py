#!/usr/bin/env python3
"""Build the one-time SQLite seed from the owner-provided map packages' source data."""
import json
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
OUTPUT=ROOT/'src/main/assets/reading-maps.json'
SOURCES=[('IT','reports/it-reading-maps-2026-10-30/it-reading-maps.json'),('Рисование','reports/drawing-reading-maps-2026-10-30/drawing-reading-maps.json')]
SUPPLEMENT=ROOT/'data/reading-map-supplement.json'

def build():
    books={};maps=[]
    for family,filename in SOURCES:
        source=json.loads((ROOT/filename).read_text())
        for bid,book in source['books'].items():books[bid]={'title':book['title'],'author':book.get('author','')}
        for route in source['maps']:
            maps.append({'id':('drawing-' if family=='Рисование' else '')+route['map_id'],'title':route['title'],'family':family,
                'nodes':[{'id':n['node_id'],'books':[r['book_id'] for r in n['book_refs']],'selection':n.get('selection_policy','single')} for n in route['nodes']],
                'edges':[{'from':e['from_node_id'],'to':e['to_node_id'],'kind':{'recommended_next':'next','optional_branch':'branch','parallel_support':'support'}.get(e.get('relation'),'next')} for e in route['edges']]})
    if SUPPLEMENT.exists():
        supplement=json.loads(SUPPLEMENT.read_text())
        remaps=supplement['idRemaps']
        books={remaps.get(bid,bid):info for bid,info in books.items()}
        books.update(supplement['books'])
        for route in maps:
            for node in route['nodes']:node['books']=list(dict.fromkeys(remaps.get(bid,bid) for bid in node['books']))
        by_id={route['id']:route for route in maps}
        for item in supplement['extensions']:
            route=by_id[item['mapId']];route['nodes'].append(item['node']);route['edges'].append(item['edge'])
        maps.extend(supplement['newMaps'])
    if len({route['id'] for route in maps})!=len(maps):raise ValueError('Duplicate map IDs')
    for route in maps:
        nodes={node['id'] for node in route['nodes']}
        if len(nodes)!=len(route['nodes']):raise ValueError('Duplicate node IDs: '+route['id'])
        for node in route['nodes']:
            if not node['books'] or len(node['books'])>4 or len(node['books'])!=len(set(node['books'])):raise ValueError('Invalid book group: '+node['id'])
            for bid in node['books']:
                if bid not in books:raise ValueError('Unknown book: '+bid)
        for edge in route['edges']:
            if edge['from'] not in nodes or edge['to'] not in nodes:raise ValueError('Unknown edge endpoint: '+route['id'])
    OUTPUT.parent.mkdir(parents=True,exist_ok=True)
    OUTPUT.write_text(json.dumps({'version':1,'books':books,'maps':maps},ensure_ascii=False,indent=2)+'\n')
    print(f'{len(maps)} maps, {len(books)} stable book IDs → {OUTPUT}')

if __name__=='__main__':build()
