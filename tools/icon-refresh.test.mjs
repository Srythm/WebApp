import { DatabaseSync } from 'node:sqlite'
import { readFileSync } from 'node:fs'
import assert from 'node:assert/strict'
import test from 'node:test'

const schema = JSON.parse(readFileSync('app/schemas/com.webapp.manager.data.AppDatabase/2.json'))
const dao = readFileSync('app/src/main/java/com/webapp/manager/data/WebAppDao.kt', 'utf8')
const query = dao.match(/@Query\("(UPDATE web_apps SET icon [^"]+)"\)/)[1]

test('a delayed icon download cannot restore deleted rows or revert edits', () => {
    const db = new DatabaseSync(':memory:')
    db.exec(schema.database.entities[0].createSql.replace('${TABLE_NAME}', 'web_apps'))
    db.exec("INSERT INTO web_apps VALUES ('id','initial','site','',100,0,'','','[]','',0,1)")
    const refresh = () => db.prepare(query).run({id: 'id', url: 'site', oldIcon: '', newIcon: 'new'}).changes
    db.exec("UPDATE web_apps SET name='edited'")
    assert.equal(refresh(), 1)
    assert.equal(db.prepare('SELECT name FROM web_apps').get().name, 'edited')
    assert.equal(refresh(), 0)
    db.exec("UPDATE web_apps SET url='other', icon=''")
    assert.equal(refresh(), 0)
    db.exec("DELETE FROM web_apps")
    assert.equal(refresh(), 0)
    assert.equal(db.prepare('SELECT COUNT(*) AS n FROM web_apps').get().n, 0)
    db.close()
})
