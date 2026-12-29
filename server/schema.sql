CREATE TABLE IF NOT EXISTS reports(
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 username TEXT NOT NULL, created_at TEXT NOT NULL,
 user_agent TEXT, device TEXT, location TEXT,
 lat REAL NOT NULL, lng REAL NOT NULL,
 category TEXT NOT NULL CHECK(category IN('Needs Help','Feeding Spot','Up for Adoption')),
 description TEXT NOT NULL);
