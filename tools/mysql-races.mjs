// Only called after mysql-check has verified its disposable datadir.
import assert from 'node:assert/strict'

export async function checkRaces({sql, api, login, queueOnBatch}) {
  const db = stmt => sql('USE xuejitai;\n'+stmt)
  db("INSERT INTO t_user(id,username,password,role,display_name,status) SELECT 91991,'A91991',password,'admin','独立审批','active' FROM t_user WHERE username='T0012';"
    +"INSERT INTO t_user(id,username,password,role,display_name,status) SELECT 91992,'A91992',password,'admin','第二审批人','active' FROM t_user WHERE username='T0012';"
    +"UPDATE t_user SET role='teacher',token_version=token_version+1 WHERE username='T0012'")
  const teacher = await login('T0012'), admin = await login('A91991')
  const admins = [admin,await login('A91992')]
  const users = await Promise.all(Array.from({length:9}, async (_,i)=>{
    const no=String(20230101+i)
    return {no, token:await login(no)}
  }))
  const create = id => db("INSERT INTO t_batch(id,course_id,class_id,semester_id,class_name,status,version) VALUES ("
    +id+",2001,1001,'race-"+id+"','并发测试班','empty',0)")
  const batch = id => '/courses/CS101/batches/id-'+id
  const save = (id,no,version,score) => api(batch(id)+'/grades',teacher,{version,grades:[{no,score}]},'PUT',0)
  const reg = (id,user,op) => api('/registration/'+id,user.token,{op},'POST',0)
  const audit = () => Number(db("SELECT COUNT(*) FROM t_change WHERE course_code='CS101' AND kind='score'"))
  const tag = result => result.status+'/'+result.code
  const state = id => db("SELECT version,status,(SELECT COUNT(*) FROM t_grade WHERE batch_id=b.id),"
    +"(SELECT COUNT(*) FROM t_elective WHERE batch_id=b.id) FROM t_batch b WHERE id="+id)
  const prepare = async id => {
    create(id)
    await api('/registration/'+id,teacher,{op:'capacity',value:'1'})
    assert.equal(tag(await reg(id,users[0],'join')),'200/OK')
  }

  for (const dropFirst of [true,false]) {
    const id = dropFirst ? 91001 : 91002
    await prepare(id)
    const before = audit()
    const drop = () => reg(id,users[0],'drop')
    const write = () => save(id,users[0].no,1,0)
    const results = await queueOnBatch(id,dropFirst ? [drop,write] : [write,drop])
    console.log('Drop vs save',dropFirst,results)
    assert.deepEqual(results.map(tag),['200/OK',dropFirst?'409/VERSION_CONFLICT':'400/BAD_REQUEST'])
    assert.equal(state(id),dropFirst?'2\tempty\t0\t0':'2\tdraft\t1\t1')
    assert.equal(audit(),before+(dropFirst?0:1))
    if (!dropFirst) assert.equal(db('SELECT score FROM t_grade WHERE batch_id='+id),'0')
  }

  // Protect both teacher deletion paths against a reversed grade/batch lock order.
  for (const memberOnly of [true,false]) {
    const id=memberOnly?91006:91007
    await prepare(id)
    const url=batch(id)+(memberOnly?'/members/'+users[0].no:'')
    const before=audit()
    const responses=await queueOnBatch(id,[
      ()=>save(id,users[0].no,1,78),
      ()=>api(url,teacher,{},'DELETE',0)
    ])
    console.log('Save vs delete',url,responses.map(tag))
    assert.deepEqual(responses.map(tag),['200/OK','409/VERSION_CONFLICT'])
    assert.equal(state(id),'2\tdraft\t1\t1')
    assert.equal(db('SELECT score FROM t_grade WHERE batch_id='+id),'78')
    assert.equal(audit(),before+1)
  }

  for (const saveFirst of [true,false]) {
    const id=saveFirst?91003:91004
    await prepare(id)
    const before=audit()
    const {id:req}=await api('/requests',teacher,{kind:'publish',batch:String(id),reason:'并发改分'})
    assert.match(req,/^[a-f0-9-]{36}$/)
    const decide=()=>api('/requests/'+req+'/decision',admin,{state:'approved',answer:'仅批准送审版本'},'POST',0)
    const change=()=>save(id,users[0].no,1,89)
    const responses=await queueOnBatch(id,saveFirst?[change,decide]:[decide,change])
    assert.deepEqual(responses.map(tag),['200/OK',saveFirst?'409/STALE':'200/OK'])
    assert.equal(state(id),'2\tdraft\t1\t1')
    assert.equal(db('SELECT score FROM t_grade WHERE batch_id='+id),'89')
    assert.equal(audit(),before+1)
    assert.equal(db("SELECT revision,state,handler IS NULL,pending_key IS NULL FROM t_request WHERE id='"+req+"'"),
      saveFirst?'1\tpending\t1\t0':'1\tapproved\t0\t1')
    assert.equal(tag(await api(batch(id)+'/confirm',teacher,{version:2},'POST',0)),'409/REVIEW_REQUIRED')
    assert.equal(state(id),'2\tdraft\t1\t1')
    console.log('PASS: saveFirst='+saveFirst,'old approval cannot publish new version',responses.map(tag))
  }
  // The first key is inserted before validation fails on the second key.
  const key='batch-91004-2'
  assert.equal(tag(await api('/desk/read',teacher,[key,'invalid'],'POST',0)),'400/BAD_REQUEST')
  assert.equal(db("SELECT COUNT(*) FROM t_seen WHERE account='T0012' AND event_key='"+key+"'"),'0')
  console.log('PASS: invalid read rolled back earlier insert')

  // Only in the disposable database, fail the grade update after the batch
  // version and audit insert have executed. The entire transaction must abort.
  const failureId=91005
  await prepare(failureId)
  const auditBefore=audit()
  db("CREATE TRIGGER reject_test_update BEFORE UPDATE ON t_grade FOR EACH ROW "
    +"SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='intentional rollback test'")
  try {
    assert.equal(tag(await save(failureId,users[0].no,1,88)),'500/INTERNAL_ERROR')
  } finally {
    db('DROP TRIGGER reject_test_update')
  }
  assert.equal(state(failureId),'1\tdraft\t1\t1')
  assert.equal(db('SELECT score IS NULL,saved_at IS NULL FROM t_grade g JOIN t_batch b ON b.id=g.batch_id WHERE b.id='+failureId),'1\t1')
  assert.equal(audit(),auditBefore)
  assert.equal(tag(await save(failureId,users[0].no,1,88)),'200/OK')
  assert.equal(state(failureId),'2\tdraft\t1\t1')
  assert.equal(audit(),auditBefore+1)
  console.log('PASS: deliberate SQL failure rolled back batch, grade and audit; original version reusable')

  // Stress requests have no test locks or artificial delays. A successful reply
  // must correspond to the exact winning student, answer, score or note in SQL.
  const metrics = new Map()
  const times = n => Array.from({length:n},(_,i)=>i)
  async function burst(name,operations,loser) {
    const started=performance.now()
    const replies=await Promise.all(operations.map(async action=>{
      const start=performance.now()
      const result=await action()
      return {tag:tag(result),ms:performance.now()-start}
    }))
    const elapsed=performance.now()-started
    const winners=replies.flatMap((r,i)=>r.tag==='200/OK'?[i]:[])
    const actual=replies.map(r=>r.tag)
    assert.equal(winners.length,1,name+' '+actual)
    assert.ok(replies.every(r=>r.tag==='200/OK'||r.tag===loser),name+' '+actual)
    if (!metrics.has(name)) metrics.set(name,{name,width:operations.length,loser,durations:[],elapsed:0,ok:0})
    const stats=metrics.get(name)
    stats.elapsed+=elapsed
    stats.durations.push(...replies.map(r=>r.ms))
    stats.ok+=winners.length
    return winners[0]
  }

  const width=64
  const checkAfterRestart=[]
  const expectRow=(query,value)=>{
    assert.equal(db(query),value)
    checkAfterRestart.push([query,value])
  }
  for (let round=0;round<3;round++) {
    const id=92000+round
    create(id)
    await api('/registration/'+id,teacher,{op:'capacity',value:'1'})
    const winner=await burst('last-seat',users.map(user=>()=>reg(id,user,'join')),'409/UNAVAILABLE')
    assert.equal(state(id),'1\tdraft\t1\t1')
    const no=users[winner].no
    expectRow('SELECT g.student_no,e.student_no FROM t_grade g JOIN t_elective e ON e.grade_id=g.id '
      +'AND e.batch_id=g.batch_id WHERE g.batch_id='+id,no+'\t'+no)

    const before=audit()
    const score=await burst('save-version',times(width).map(i=>()=>save(id,no,1,i)),'409/VERSION_CONFLICT')
    assert.equal(audit(),before+1)
    assert.equal(state(id),'2\tdraft\t1\t1')
    expectRow('SELECT score FROM t_grade WHERE batch_id='+id,String(score))

    const request=await api('/requests',teacher,{kind:'publish',batch:String(id),reason:'并发送审'})
    assert.match(request.id,/^[a-f0-9-]{36}$/)
    const decision='/requests/'+request.id+'/decision'
    const approved=await burst('decision',times(width).map(i=>()=>api(decision,admins[i%2],
      {state:'approved',answer:'approve-'+i},'POST',0)),'409/CLOSED')
    expectRow("SELECT state,handler,answer,revision,pending_key IS NULL,handled_at IS NOT NULL "
      +"FROM t_request WHERE id='"+request.id+"'",'approved\t'+(approved%2?'A91992':'A91991')+'\tapprove-'+approved+'\t2\t1\t1')
    assert.equal(state(id),'2\tdraft\t1\t1')
    await api(batch(id)+'/confirm',teacher,{version:2})
    assert.equal(state(id),'3\tconfirmed\t1\t1')
    expectRow('SELECT version,status FROM t_batch WHERE id='+id,'3\tconfirmed')

    // Reuse a published zero score, independent of the winner of the score race.
    const gid=93000+round
    const supportBatch=94000+round
    create(supportBatch)
    db("UPDATE t_batch SET status='confirmed' WHERE id="+supportBatch+";"
      +"INSERT INTO t_grade(id,batch_id,student_no,student_name,score) VALUES ("+gid+","+supportBatch+",'20230101','测试学生',0)")
    const follow=(action,note,token=teacher)=>api('/insights/'+gid,token,{action,note},'POST',0)
    const plan=await burst('plan',times(width).map(i=>()=>follow('plan','plan-'+i)),'409/EXISTS')
    assert.equal(tag(await follow('close','early')),'409/STATE')
    const reply=await burst('reply',times(width).map(i=>()=>follow('reply','reply-'+i,users[0].token)),'409/STATE')
    const close=await burst('close',times(width).map(i=>()=>follow('close','close-'+i)),'409/STATE')
    expectRow('SELECT plan_text,feedback,outcome FROM t_support WHERE grade_id='+gid,
      'plan-'+plan+'\treply-'+reply+'\tclose-'+close)
    // Exercise the same read model as the teacher and student after contention.
    const registration='/registration/'+supportBatch
    await api(registration,users[0].token,{op:'makeup'})
    await api(registration,teacher,{op:'result',kind:'makeup',no:users[0].no,value:'78'})
    for (const token of [teacher,users[0].token]) {
      const {cases} = await api('/insights',token)
      const record = cases.find(row=>row.gid===String(gid))
      assert.equal(record.outcome,'close-'+close)
      assert.equal(record.score,0)
      assert.equal(record.bid,String(supportBatch))
      assert.ok(record.assessment.failed>=1)
      assert.deepEqual(record.exams,[{kind:'makeup',original_score:0,result_score:78}])
    }
    const other=await api('/insights',users[1].token)
    assert.ok(other.cases.every(row=>row.student_no===users[1].no))
    expectRow("SELECT original_score,result_score FROM t_exam WHERE batch_id="+supportBatch,"0\t78")
    console.log('PASS: burst round, role-scoped support and exam evidence',round+1)
  }

  const summary = [...metrics.values()].map(({name,width,loser,durations,elapsed,ok})=>{
    const total=durations.length
    const rejected=total-ok
    durations.sort((a,b)=>a-b)
    return {name,width,total,ok,rejected,loser,okPct:+(100*ok/total).toFixed(2),
      conflictPct:+(100*rejected/total).toFixed(2),elapsedMs:Math.round(elapsed),
      p95Ms:Math.ceil(durations[Math.ceil(total*0.95)-1])}
  })
  console.table(summary)
  return () => {
    for (const [query,value] of checkAfterRestart) assert.equal(db(query),value)
    console.log('PASS: SQL invariants after restart',checkAfterRestart.length)
    return {summary,restartChecks:checkAfterRestart.length}
  }
}
