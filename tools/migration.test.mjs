import { DatabaseSync } from 'node:sqlite'
import { readFileSync } from 'node:fs'
import assert from 'node:assert/strict'
import test from 'node:test'

const source = readFileSync('app/src/main/java/com/webapp/manager/data/AppDatabase.kt', 'utf8')
function open(version) {
    const db = new DatabaseSync(':memory:')
    const schema = JSON.parse(readFileSync(`app/schemas/com.webapp.manager.data.AppDatabase/${version}.json`))
    db.exec(schema.database.entities[0].createSql.replace('${TABLE_NAME}', 'web_apps'))
    return db
}

for (const version of [1, 2, 3]) {
    test(`Room v${version} upgrade preserves data and keeps the default login environment`, () => {
        const db = open(version)
        const current = open(4)
        db.exec(`INSERT INTO web_apps VALUES ('id','name','site','ua',125,1,'red','black','[]','icon',7${version === 3 ? ',0,0' : version === 2 ? ',0' : ''})`)
        for (let v = version; v < 4; v++) {
            const migration = source.split(`object : Migration(${v}, ${v+1})`)[1]
            db.exec(migration.match(/execSQL\("([^"]+)"\)/)[1])
        }
        const columns = db => db.prepare('PRAGMA table_info(web_apps)').all()
        assert.deepEqual(columns(db), columns(current))
        const row = db.prepare('SELECT * FROM web_apps').get()
        assert.equal(row.name, 'name')
        assert.equal(row.zoom, 125)
        assert.equal(row.script_menu_enabled, version === 1 ? 1 : 0)
        assert.equal(row.isolated_profile, 0)
        assert.equal(row.screen_mode, 'FULLSCREEN')
        db.close()
        current.close()
    })
}
