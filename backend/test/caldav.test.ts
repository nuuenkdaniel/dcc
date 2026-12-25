import {test} from 'node:test'
import assert from 'node:assert/strict'
import {readCalendarConfig, calendarClient} from '../src/caldav.js'
test('calendar configuration gates and outbound origins fail closed',async()=>{
 assert.equal(readCalendarConfig({}),null)
 assert.equal(readCalendarConfig({NEXTCLOUD_SYNC_ENABLED:'false'}),null)
 assert.throws(()=>readCalendarConfig({NEXTCLOUD_SYNC_ENABLED:'true'}))
 const config=readCalendarConfig({NEXTCLOUD_SYNC_ENABLED:'true',NEXTCLOUD_URL:'https://cloud.example.test',NEXTCLOUD_USERNAME:'test',NEXTCLOUD_APP_PASSWORD:'fixture'})!
 assert.equal(config.interval,600)
 const client=calendarClient(config)
 await assert.rejects(client.fetchOverride!('https://other.example.test'),/origin/)
})

import {subscriptions} from '../src/sync.js'
test('discover only subscribed event collections and never expose a feed link',async()=>{
 const homeUrl='https://cloud.example.test/dav/calendars/user/'
 const row=(href:string,name:string)=>({href,props:{resourcetype:{subscribed:{}},displayname:'https://private.invalid/token',supportedCalendarComponentSet:{comp:{_attributes:{name}}}}})
 const client=calendarClient({url:homeUrl,username:'test',password:'test',past:30,future:12,interval:600})
 client.account={homeUrl} as typeof client.account
 const rows=[row('events/','VEVENT'),row('tasks/','VTODO')]
 client.propfind=async()=>rows as any
 assert.deepEqual(await subscriptions(client),[{url:homeUrl+'events/',displayName:'Subscribed calendar',readOnly:true}])
 rows.push(row('https://external.invalid/feed','VEVENT'))
 await assert.rejects(subscriptions(client),/Invalid subscription/)
})
