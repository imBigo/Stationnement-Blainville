"""Refresh Blainville's bundled district and cycle layers from the City's public KML."""
import json
import tempfile
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

SOURCE = 'https://blainville.ca/api/v1/pois'
OUTPUT = Path(__file__).resolve().parents[1] / 'app/src/main/assets/carte.txt'
BIKE = {95: 'chaussee-designee', 96: 'criblure-de-pierre', 97: 'en-site-propre',
        98: 'la-route-verte', 99: 'non-conviviale', 100: 'sur-route'}


def download(url, headers=None):
    extra = ['--dump-header', headers] if headers else []
    return subprocess.check_output(['curl', '-fsS', '--max-time', '40', '--retry', '2',
                                    '--max-filesize', '3000000', '--proto', '=https', *extra, url])


def coordinates(element):
    points = []
    for pair in element.text.split():
        lon, lat = map(float, pair.split(',')[:2])
        if not (45.60 < lat < 45.74 and -73.97 < lon < -73.76):
            raise ValueError('Point outside the map')
        point = (round(lat * 1e6), round(lon * 1e6))
        if not points or points[-1] != point:
            points.append(point)
    if len(points) < 2:
        raise ValueError('Empty path')
    return points


def encode(points):
    """Polyline delta encoding at six decimal places. One independent path per line."""
    output = []
    previous = (0, 0)
    for point in points:
        for value, last in zip(point, previous):
            delta = (value - last) << 1
            if delta < 0:
                delta = ~delta
            while delta >= 32:
                output.append(chr(95 + (delta & 31)))
                delta >>= 5
            output.append(chr(63 + delta))
        previous = point
    return ''.join(output)


def label_point(ring):
    """Choose a point strictly inside even concave districts, away from narrow tips."""
    south, north = min(ring)[0], max(ring)[0]
    spans = []
    for i in range(1, 20):
        lat = south + (north - south) * i // 20
        borders = sorted(x + (lat - y) * (u - x) / (v - y)
                         for (y, x), (v, u) in zip(ring, ring[1:]) if (y > lat) != (v > lat))
        for left, right in zip(borders[::2], borders[1::2]):
            spans.append(((right - left) * (1 - abs(i - 10) / 12), lat, round((right + left) / 2)))
    _, lat, lon = max(spans)
    return lat, lon


def build(catalog, fetch):
    districts, routes, sources = {}, {}, {}
    for row in catalog['data']['pois']:
        tags = row['categoriesID']
        tags = set(tags.values() if isinstance(tags, dict) else tags)
        if not row.get('kml') or not tags.intersection({67, 94}):
            continue
        if not row['kml'].startswith('https://blainville.ca/storage/app/uploads/public/'):
            raise ValueError('Unexpected external KML source')
        xml, etag = fetch(row['kml'])
        root = ET.fromstring(xml)
        if 67 in tags:
            district, name = re.fullmatch(r'District (\d+) [-–] (.+)', row['nom']).groups()
            number = int(district)
            sources[number] = [row['kml'], etag]
            ring, = root.findall('.//{*}Polygon//{*}coordinates')
            points = coordinates(ring)
            if points[0] != points[-1] or number in districts:
                raise ValueError('Invalid district boundary')
            lat, lon = label_point(points)
            districts[number] = f'{number}\t{name}\t{lat}\t{lon}\t{encode(points)}'
        else:
            category, = tags.intersection(BIKE)
            if row['slug'] != BIKE[category] or category in routes:
                raise ValueError('Unexpected cycle category')
            sources[category] = [row['kml'], etag]
            lines = root.findall('.//{*}LineString/{*}coordinates')
            if not lines:
                raise ValueError('Missing cycle paths')
            routes[category] = [f'{category}\t{encode(coordinates(line))}' for line in lines]
    if set(districts) != set(range(1, 13)) or routes.keys() != BIKE.keys():
        raise ValueError('Incomplete municipal data')
    rows = [districts[k] for k in sorted(districts)]
    rows.extend(line for key in sorted(routes) for line in routes[key])
    OUTPUT.write_text('\n'.join(rows) + '\n', encoding='utf-8')

    OUTPUT.with_name('carte-sources.json').write_text(
        json.dumps(sources, sort_keys=True, indent=2) + '\n', encoding='utf-8')


def kml(url):
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / 'headers'
        xml = download(url, str(path))
        tag = re.search(r'(?im)^etag:[ \t]*([^\r\n]+)', path.read_text())
        return xml, tag[1].strip() if tag else ''


if __name__ == '__main__':
    build(json.loads(download(SOURCE)), kml)
