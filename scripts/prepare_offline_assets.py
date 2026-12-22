#!/usr/bin/env python3
"""Reproducible bundled atlas: real public-domain geography, not preview activity.
Run from any directory. Network is needed only to regenerate these shipped assets.
"""
import hashlib
import json
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / 'app/src/main/assets/heatmark'
COMMIT = 'ca96624a56bd078437bca8184e78163e5039ad19'
URL = f'https://raw.githubusercontent.com/nvkelso/natural-earth-vector/{COMMIT}/geojson/ne_110m_admin_0_countries.geojson'

def main():
    raw = subprocess.check_output(['curl', '--fail', '--silent', '--show-error', '--location', '--max-time', '60', URL])
    countries = json.loads(raw)
    assert countries['type'] == 'FeatureCollection' and len(countries['features']) > 170
    world = {'type': 'FeatureCollection', 'features': [
        {'type': 'Feature', 'properties': {'name': f['properties']['NAME_EN']}, 'geometry': f['geometry']}
        for f in countries['features']
    ]}
    overview = {
        'version': 8, 'name': 'Heatmark offline overview',
        'sources': {'world': {'type': 'geojson', 'data': 'asset://heatmark/world.geojson',
                              'attribution': 'Made with Natural Earth'}},
        'layers': [
            {'id': 'background', 'type': 'background', 'paint': {'background-color': '#F1F5F4'}},
            {'id': 'landuse-world', 'type': 'fill', 'source': 'world', 'paint': {'fill-color': '#E8EEEB'}},
            {'id': 'country-boundaries', 'type': 'line', 'source': 'world',
             'paint': {'line-color': '#B8C8D0', 'line-width': .6}}
        ]
    }
    atlas = json.loads(json.dumps(overview))
    atlas['name'] = 'Heatmark local atlas'
    atlas['glyphs'] = 'https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf'
    atlas['sources']['streets'] = {'type': 'vector', 'url': 'https://tiles.openfreemap.org/planet',
        'attribution': '© OpenStreetMap contributors | © OpenMapTiles | OpenFreeMap'}
    def layer(name, kind, source_layer, paint, **extra):
        return dict(id=name, type=kind, source='streets', **{'source-layer': source_layer}, paint=paint, **extra)
    atlas['layers'] += [
        layer('water', 'fill', 'water', {'fill-color': '#DDEBF1'}),
        layer('landuse', 'fill', 'landuse', {'fill-color': '#E8EEEB'}, minzoom=8),
        layer('building', 'fill', 'building', {'fill-color': '#DEE6E5'}, minzoom=13),
        layer('waterway', 'line', 'waterway', {'line-color': '#BFD4DC', 'line-width': 1}),
        layer('road-casing', 'line', 'transportation', {'line-color': '#D7E1E5',
            'line-width': ['interpolate', ['linear'], ['zoom'], 6, .5, 14, 3, 18, 12]},
            layout={'line-cap': 'round', 'line-join': 'round'}, minzoom=6),
        layer('road-inner', 'line', 'transportation', {'line-color': '#FFFFFF',
            'line-width': ['interpolate', ['linear'], ['zoom'], 6, .3, 14, 1.5, 18, 9]},
            layout={'line-cap': 'round', 'line-join': 'round'}, minzoom=6),
        layer('road-labels', 'symbol', 'transportation_name', {'text-color': '#52656F',
            'text-halo-color': '#F1F5F4', 'text-halo-width': 1}, minzoom=13,
            layout={'symbol-placement': 'line', 'text-field': ['coalesce', ['get', 'name:latin'], ['get', 'name']],
                    'text-font': ['Noto Sans Regular'], 'text-size': 11}),
        layer('place-labels', 'symbol', 'place', {'text-color': '#52656F',
            'text-halo-color': '#F1F5F4', 'text-halo-width': 1},
            layout={'text-field': ['coalesce', ['get', 'name:latin'], ['get', 'name']],
                    'text-font': ['Noto Sans Regular'], 'text-size': 12})
    ]
    DEST.mkdir(parents=True, exist_ok=True)
    for name, value in [('world.geojson', world), ('overview.json', overview), ('atlas.json', atlas)]:
        (DEST / name).write_text(json.dumps(value, ensure_ascii=False, separators=(',', ':')) + '\n')
    (DEST / 'SOURCES.txt').write_text(
        f'Natural Earth 1:110m admin-0 countries, public domain.\nSource: {URL}\n'
        f'Original SHA256: {hashlib.sha256(raw).hexdigest()}\n'
        'Terms: https://www.naturalearthdata.com/about/terms-of-use/\n'
        'Detailed maps: OpenFreeMap / OpenMapTiles / OpenStreetMap contributors (ODbL).\n'
        'Map styles authored for Heatmark; no sample user activity is bundled.\n')
    print(f'Bundled {len(world["features"])} real country outlines; atlas and offline-only overview generated.')

if __name__ == '__main__':
    main()
