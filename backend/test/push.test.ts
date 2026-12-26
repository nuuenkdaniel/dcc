import {test} from 'node:test'
import assert from 'node:assert/strict'
import {firebaseSender} from '../src/push.js'

test('FCM v1 only sends routing metadata with a short TTL and respects provider failures',async()=>{
 const input={category:'test' as const,event:'synthetic-event',device:'synthetic-device',title:'Private title'}
 const auth={getAccessToken:async()=>'synthetic-auth'}
 const cases=[
  [200,{},'sent'],
  [404,{error:{details:[{errorCode:'UNREGISTERED'}]}},'expired'],
  [400,{error:{details:[{errorCode:'INVALID_ARGUMENT'}]}},'invalid'],
  [400,{error:{details:[{fieldViolations:[{field:'message.token'}]}]}},'expired'],
  [401,{},'retry'],[429,{},'retry'],[503,{},'retry']
 ] as const
 for(const [status,response,expected] of cases){
  const send=firebaseSender('dcc-test',async(url,init)=>{
   assert.equal(url,'https://fcm.googleapis.com/v1/projects/dcc-test/messages:send')
   assert.equal(init?.redirect,'error')
   assert.equal(new Headers(init?.headers).get('Authorization'),'Bearer synthetic-auth')
   const body=JSON.parse(String(init?.body))
   assert.deepEqual(body.message.data,{event:input.event,device:input.device,category:'test'})
   assert.equal(body.message.android.ttl,'120s')
   assert.equal(body.message.notification,undefined)
   return Response.json(response,{status})
  },auth)
  assert.equal(await send('fake-token',input),expected)
 }
})
