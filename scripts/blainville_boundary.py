"""Export the 2025 Blainville CSD outline in WGS84 for the preview map."""
import json
import subprocess
from urllib.parse import urlencode

BASE = "https://geo.statcan.gc.ca/geo_wa/rest/services/2025/lcsd000a25s_e/MapServer/0/query"
query = urlencode(dict(where="CSDUID='2473015'", outFields="CSDUID,CSDNAME", outSR=4326,
                       returnGeometry="true", f="geojson", maxAllowableOffset=0.000015,
                       geometryPrecision=6))
response = subprocess.check_output(["curl", "-fsSL", "--proto", "=https", "--max-time", "40",
                                    "--retry", "2", "--max-filesize", "1500000", BASE + "?" + query])
data = json.loads(response)
if "error" in data:
    raise ValueError(data["error"])
feature, = data["features"]
assert feature["properties"]["CSDNAME"] == "Blainville"
assert feature["properties"]["CSDUID"] == "2473015"
geometry = feature["geometry"]
assert geometry["type"] == "Polygon"
ring, = geometry["coordinates"]
assert ring[0] == ring[-1] and len(ring) > 10
assert all(-74 < x < -73.7 and 45.6 < y < 45.8 for x, y in ring)
for lon, lat in ring[:-1]:
    print(f"{lat:.6f},{lon:.6f}")
