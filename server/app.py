import os, sqlite3
from datetime import datetime, timezone, timedelta
from flask import Flask, request, jsonify, render_template_string

app = Flask(__name__)
BASE = os.path.dirname(os.path.abspath(__file__))
DB = os.path.join(BASE, "pawsmap.db")
CATS = ("Needs Help", "Feeding Spot", "Up for Adoption")

def query(sql, args=()):
    con = sqlite3.connect(DB); con.row_factory = sqlite3.Row
    with con:
        rows = [dict(r) for r in con.execute(sql, args)]
    con.close()
    return rows

with open(os.path.join(BASE, "schema.sql")) as f:
    query(f.read())

@app.get("/api/reports")
def list_reports():
    return jsonify(query("SELECT id,username,created_at,lat,lng,category,description FROM reports"))

@app.post("/api/reports")
def add_report():
    d = request.get_json(silent=True) or {}
    text = lambda k, n: str(d.get(k, "")).strip()[:n]
    try:
        lat, lng = float(d["lat"]), float(d["lng"])
        assert -90 <= lat <= 90 and -180 <= lng <= 180
    except (KeyError, ValueError, TypeError, AssertionError):
        return jsonify(error="Invalid coordinates"), 400
    name, desc, cat = text("username", 40), text("description", 500), d.get("category")
    if not name or not desc or cat not in CATS:
        return jsonify(error="Name, category and description are required"), 400
    now = datetime.now(timezone(timedelta(hours=8))).strftime("%Y-%m-%d %H:%M")
    query("INSERT INTO reports(username,created_at,user_agent,device,location,lat,lng,category,description) VALUES(?,?,?,?,?,?,?,?,?)",
          (name, now, request.headers.get("User-Agent", "")[:200], text("device", 100), text("location", 200), lat, lng, cat, desc))
    return jsonify(ok=True), 201

PAGE = """<!doctype html><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1">
<title>PawsMap reports</title><style>
body{font-family:system-ui,sans-serif;margin:0;background:#f3faf8;color:#12302c}
h1{background:#00695c;color:#fff;margin:0;padding:16px}div{overflow-x:auto;padding:16px}
table{border-collapse:collapse;width:100%}th,td{border-bottom:1px solid #b2dfdb;padding:8px;text-align:left;vertical-align:top}</style>
<h1>PawsMap reports</h1><div><table><tr><th>Username<th>Date and time<th>User-agent / device<th>User location<th>Latitude, longitude<th>Category<th>Description</tr>
{% for r in rows %}<tr><td>{{r.username}}<td>{{r.created_at}}<td>{{r.device}}<br><small>{{r.user_agent}}</small><td>{{r.location}}<td>{{r.lat}}, {{r.lng}}<td>{{r.category}}<td>{{r.description}}</tr>
{% else %}<tr><td colspan=7>No reports yet. Add one from the app.</tr>{% endfor %}</table></div>"""

@app.get("/")
def index():
    return render_template_string(PAGE, rows=query("SELECT * FROM reports ORDER BY id DESC"))

if __name__ == "__main__":
    app.run(host="0.0.0.0", port=5000)
