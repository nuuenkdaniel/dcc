import {render,screen,fireEvent} from '@testing-library/react'
import {expect,test} from 'vitest'
import {CalendarEditor} from './CalendarEditor'
import {Inbox} from './Inbox'
import type {MailState} from './useMail'

test('moving start preserves duration across midnight after temporarily clearing it',()=>{
 render(<CalendarEditor date="2026-12-03" calendars={[{id:'a',name:'Test'}]} onClose={()=>{}} onSave={()=>true}/>)
 const start=screen.getByLabelText('Starts')
 fireEvent.change(start,{target:{value:''}})
 fireEvent.change(start,{target:{value:'23:45'}})
 expect(screen.getByLabelText('Ends')).toHaveValue('00:45')
})
test('inbox reports hours since a check',()=>{
 render(<Inbox mail={{message:'',snapshot:{messages:[],briefing:[],accounts:[{last_success:new Date(Date.now()-36000000).toISOString()}]},cachedOlderMessages:[],setFilters:()=>{}} as unknown as MailState}/>)
 expect(screen.getByText(/checked 10 h ago/)).toBeTruthy()
})

test('an open email remains readable when removed from the complete page',()=>{
 history.replaceState({},'', '/inbox?message=older')
 const entry={data:{id:'older',account:'work',receivedAt:'2026-12-03T14:00Z',sender:'Test',subject:'Earlier note',body:'Sample body',attachments:[]}}
 const mail={message:'',snapshot:{messages:[entry],briefing:[],accounts:[]},bodyStates:{},cachedOlderMessages:[],setFilters:()=>{}} as unknown as MailState
 const view=render(<Inbox mail={mail}/>)
 const pane=screen.getByLabelText('Reading')
 expect(pane).toHaveTextContent('Earlier note')
 pane.scrollTop=80
 view.rerender(<Inbox mail={{...mail,snapshot:{...mail.snapshot,messages:[]}}}/>)
 expect(screen.getByLabelText('Reading')).toHaveTextContent('Earlier note')
 expect(screen.getByLabelText('Reading').scrollTop).toBe(80)
 history.replaceState({},'', '/')
})
test('all-day edit moves both dates and retains exclusive end',()=>{
 const changes:string[]=[]
 render(<CalendarEditor date="2026-12-03" calendars={[{id:'a',name:'School'}]}
    event={{id:'event',calendarId:'a',title:'Reading',start:'2026-12-03',end:'2026-12-06',allDay:true,description:'',location:''}}
    onClose={()=>{}} onSave={e=>{changes.push(e.end);return true}}/>)
 fireEvent.change(screen.getByLabelText('Date'),{target:{value:'2026-12-10'}})
 fireEvent.submit(screen.getByLabelText('Date').closest('form')!)
 expect(changes).toEqual(['2026-12-13'])
})
