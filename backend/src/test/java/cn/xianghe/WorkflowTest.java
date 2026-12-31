package cn.xianghe;

import com.fasterxml.jackson.databind.*;
import java.util.*;
import java.util.concurrent.*;
import java.time.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={
    "server.port=18080",
    "spring.datasource.url=jdbc:mysql://127.0.0.1:${DB_PORT:3306}/xianghe_test?connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8",
    "xianghe.seed="
})
@AutoConfigureMockMvc(print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
@EnabledIfEnvironmentVariable(named="XH_MYSQL_TEST",matches="yes")
class WorkflowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate sql;
    @Autowired cn.xianghe.bootstrap.SchemaUpgrade upgrade;
    private final long site = ThreadLocalRandom.current().nextLong(100000,999999)*100;
    private final long room=site+21, bed=site+31, other=site+32, nurse=site+3, person=site+40;
    private final String password=UUID.randomUUID().toString();
    private final Map<String,MockHttpSession> users = new HashMap<>();

    private boolean ownsSites;

    @BeforeEach void prepare() {
        String secret = new BCryptPasswordEncoder(4).encode(password);
        sql.update("INSERT INTO site(id,name,phone) VALUES(?, '试验南院','0'),(?, '试验北院','0')",site,site+1);
        ownsSites=true;
        sql.update("INSERT INTO person(id,site_id,name,age,gender,level,document_no) VALUES(?,?,'模拟甲',77,'女','自理','SIM-A')",person,site);
        int i=0;
        for (String login : List.of("desk","desk2","care","admin","elder","family","care2","north","admin2")) {
            i++;
            sql.update("""
                INSERT INTO account(id,site_id,username,password_hash,name,role,person_id,supervisor)
                VALUES(?,?,?,?,?,?,?,?)
                """,site+i,login.equals("north")?site+1:site,login+site,secret,login,
                    login.equals("north")?"desk":login.replace("2",""),
                    login.equals("elder")?person:null,login.equals("admin"));
        }
        sql.update("INSERT INTO family_relationship(site_id,person_id,account_id,kinship) VALUES(?,?,?,'家属')",site,person,site+6);
        for(int offset=0;offset<=1;offset++) {
            sql.update("INSERT INTO room(id,site_id,floor,room_no) VALUES(?,?,2,'202')",room+offset,site+offset);
            sql.update("INSERT INTO bed(id,site_id,room_id,position_no) VALUES(?,?,?,1)",bed+10*offset,site+offset,room+offset);
        }
        sql.update("INSERT INTO bed(id,site_id,room_id,position_no) VALUES(?,?,?,2)",other,site,room);
    }

    @AfterEach void removeOwnFixtures() {
        if (!ownsSites) return;
        for (String table : List.of("care_plan_period","stay_preference","outing","meal_order","meal_menu","account_invitation",
                "staff_assignment","family_relationship","stay_authorization","audit","care_change","care_record",
                "stay_difference","stay","bed","room","account","person")) {
            sql.update("DELETE FROM "+table+" WHERE site_id IN (?,?)",site,site+1);
        }
        sql.update("DELETE FROM site WHERE id IN (?,?)",site,site+1);
    }

    private synchronized MockHttpSession login(String user) throws Exception {
        if (users.get(user)==null) {
            var result=mvc.perform(post("/api/login").header("X-Xianghe","1").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("username",user+site,"password",password)))).andReturn();
            assertEquals(200,result.getResponse().getStatus());
            users.put(user,(MockHttpSession)result.getRequest().getSession(false));
        }
        return users.get(user);
    }

    private JsonNode call(String user,String path,Object body,int status) throws Exception {
        var request=body==null ? get("/api"+path) : post("/api"+path).header("X-Xianghe","1")
            .contentType("application/json").content(json.writeValueAsBytes(body));
        if (user!=null) request.session(login(user));
        var res=mvc.perform(request).andReturn().getResponse();
        assertEquals(status,res.getStatus(),path+" "+res.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        return json.readTree(res.getContentAsByteArray()).path("data");
    }

    private Map<String,Object> personalChoices(int revision, String food) {
        return new HashMap<>(Map.of("revision",revision,"favorites",food,"avoidances","不用香菜",
                "interests","围棋","habits","请先敲门"));
    }

    @Test void residentMayChangeOrClearPreferencesButOldVersionsNeverReplaceNewOnes() throws Exception {
        long stay=checkIn();
        String path="/preferences/"+stay;
        var empty=call("elder",path,null,200);
        assertEquals(0,empty.get("revision").asInt());
        assertEquals("",empty.get("favorites").asText());
        var first=call("elder",path,personalChoices(0,"  南瓜粥   "),200);
        assertEquals("南瓜粥",first.get("favorites").asText());
        assertEquals(1,first.get("revision").asInt());
        assertEquals(first,call("care",path,null,200));
        assertFalse(call("admin","/audit",null,200).toString().contains("请先敲门"));
        call("elder",path,personalChoices(0,"旧页面"),409);
        var invalid=personalChoices(1,"清淡");
        invalid.remove("habits");
        call("elder",path,invalid,400);
        call("elder",path,personalChoices(-1,"清淡"),400);
        call("elder",path,personalChoices(1,"茶".repeat(161)),400);
        assertEquals(first,call("elder",path,null,200));
        var changed=call("elder",path,personalChoices(1,"茶".repeat(160)),200);
        assertEquals(2,changed.get("revision").asInt());
        var clear=Map.of("revision",2,"favorites","","avoidances","","interests","","habits","");
        var cleared=call("elder",path,clear,200);
        assertEquals(3,cleared.get("revision").asInt());
        for(String key:List.of("favorites","avoidances","interests","habits")) assertEquals("",cleared.get(key).asText());
        call("elder",path,personalChoices(0,"旧页面"),409);
        assertEquals(cleared,call("care",path,null,200));
    }

    @Test void preferenceReadsFollowAssignmentsAndNeverFollowTheBedOrFamilyScope() throws Exception {
        long stay=checkIn();
        String path="/preferences/"+stay;
        var item=personalChoices(0,"新鲜豆浆");
        var saved=call("elder",path,item,200);
        call("desk",access(stay,site+6),grant("CARE"),200);
        call(null,path,null,401);
        for(String role:List.of("admin","desk","family","care2")) {
            call(role,path,null,403);
            call(role,path,item,403);
        }
        assertFalse(call("family","/home",null,200).toString().contains("新鲜豆浆"));
        call("care",path,personalChoices(1,"代改"),403);
        sql.update("UPDATE account SET role='care' WHERE id=? AND site_id=?",site+8,site+1);
        call("north",path,null,404);
        long otherStay=call("desk","/stays",form(other,"SIM-OTHER"),200).asLong();
        call("elder","/preferences/"+otherStay,null,403);
        call("elder","/preferences/"+otherStay,item,403);
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",site+7),200);
        call("care",path,null,403);
        assertEquals(saved,call("care2",path,null,200));
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        call("elder",path,null,409);
        call("elder",path,personalChoices(1,"误写"),409);
        assertEquals(0,call("elder","/preferences/"+checkIn(),null,200).get("revision").asInt());
    }

    @Test void parallelFirstPreferenceEditsOnlySaveOneVersion() throws Exception {
        String path="/preferences/"+checkIn();
        var pool=Executors.newFixedThreadPool(2);
        try {
            var start=new CyclicBarrier(2);
            var first=pool.submit(()->racePost("elder",path,personalChoices(0,"热茶"),start));
            var second=pool.submit(()->racePost("elder",path,personalChoices(0,"小米粥"),start));
            assertEquals(List.of(200,409),java.util.stream.Stream.of(first.get(15,TimeUnit.SECONDS),
                    second.get(15,TimeUnit.SECONDS)).sorted().toList());
            assertEquals(1,call("elder",path,null,200).get("revision").asInt());
        } finally { pool.shutdownNow(); }
    }

    @Test void ordinarySessionsCannotBecomeTesters() throws Exception {
        var target = Map.of("username", "admin");
        call(null,"/tester/accounts",null,401);
        call(null,"/tester/switch",target,401);
        call("admin","/tester/accounts",null,403);
        call("desk","/tester/switch",target,403);
        call("admin","/tester/switch",target,403);
        call("desk","/tester/switch",Map.of("username"," "),400);
        call("desk","/tester/switch",Map.of("username","X".repeat(41)),400);
        call("desk","/tester/switch",Map.of("username","admin","testMode",true),400);
        assertFalse(call("desk","/me",null,200).get("testMode").asBoolean());
        assertEquals("desk",call("desk","/me",null,200).get("role").asText());
    }

    private LocalDate today() { return LocalDate.now(ZoneId.of("Asia/Shanghai")); }

    private Map<String,Object> form(long selected, String document) {
        var fields = new HashMap<String,Object>();
        fields.put("bedId",selected);
        fields.put("documentNo",document);
        fields.put("nurseId",nurse);
        fields.put("name","模拟甲");
        fields.put("age",77);
        fields.put("level","自理");
        fields.put("gender","女");
        fields.put("admittedOn",today().toString());
        fields.put("contactName","林丙");
        fields.put("contactPhone","00000000001");
        return fields;
    }

    private Map<String,Object> checkout() {
        return new HashMap<>(Map.of("movedOut",true,"handedOver",true,"checked",true,"movedOutOn",today().toString(),
                "hasDifferences",false,"differences",List.of()));
    }

    private long checkIn() throws Exception {
        var form=form(bed,"SIM-A");
        form.put("personId",person);
        return call("desk","/stays",form,200).asLong();
    }

    private Map<String,Object> entry(long stay) {
        return Map.of("stayId",stay,"requestId",UUID.randomUUID().toString(),"kind","散步","summary","庭院小坐","internalNote","仅供交班",
            "happenedAt",LocalDateTime.now(ZoneId.of("Asia/Shanghai")).withNano(0).toString());
    }
    private int race(String user,Map<String,Object> fields,CyclicBarrier barrier) throws Exception {
        var request=post("/api/stays").header("X-Xianghe","1").contentType("application/json")
                .content(json.writeValueAsBytes(fields)).session(login(user));
        barrier.await(10,TimeUnit.SECONDS);
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    @Test void c01c02TwoDesksOnlyOneCommittedStayInTenRounds() throws Exception {
        var pool=Executors.newFixedThreadPool(2);
        try {
            for(int i=0;i<10;i++) {
                for(String clerk : List.of("desk","desk2")) {
                    var view=call(clerk,"/beds",null,200).get(0);
                    assertEquals("FREE",view.path("state").asText());
                    assertFalse(view.has("holdUntil"));
                }
                var barrier=new CyclicBarrier(2);
                var left=pool.submit(()->race("desk",form(bed,"SIM-B"),barrier));
                var right=pool.submit(()->race("desk2",form(bed,"SIM-C"),barrier));
                assertEquals(Set.of(200,409), new HashSet<>(List.of(left.get(15,TimeUnit.SECONDS),right.get(15,TimeUnit.SECONDS))));
                var list=call("desk","/stays",null,200);
                assertEquals(i+1,list.size());
                assertEquals(1,sql.queryForObject("SELECT COUNT(*) FROM stay WHERE site_id=? AND active_bed=?",Integer.class,site,bed));
                if(i==0) assertEquals(2,sql.queryForObject("SELECT COUNT(*) FROM person WHERE site_id=?",Integer.class,site));
                call("desk","/stays/"+list.get(0).path("id").asLong()+"/discharge",checkout(),200);
            }
        } finally { pool.shutdownNow(); }
    }

    @Test void c05NewDocumentCannotRaceForTwoBeds() throws Exception {
        var pool=Executors.newFixedThreadPool(2);
        try {
            var barrier=new CyclicBarrier(2);
            var left=pool.submit(()->race("desk",form(bed,"SIM-B"),barrier));
            var right=pool.submit(()->race("desk2",form(other,"sim-b"),barrier));
            assertEquals(Set.of(200,409),new HashSet<>(List.of(left.get(15,TimeUnit.SECONDS),right.get(15,TimeUnit.SECONDS))));
            assertEquals(1,call("desk","/stays",null,200).size());
        } finally { pool.shutdownNow(); }
    }

    @Test void c03c04c05ValidateEveryFieldAndRollback() throws Exception {
        for(String key:form(bed,"SIM-B").keySet()){
            var fields=form(bed,"SIM-B");
            fields.remove(key);
            call("desk","/stays",fields,400);
        }
        var invalid=form(bed,"SIM-B");
        invalid.put("admittedOn",today().plusDays(1).toString());
        call("desk","/stays",invalid,400);
        invalid=form(bed,"SIM-B");
        invalid.put("name","长".repeat(41));
        call("desk","/stays",invalid,400);
        call("desk","/stays",form(bed,"000017"),400);
        assertEquals(1,sql.queryForObject("SELECT COUNT(*) FROM person WHERE site_id=?",Integer.class,site));
        assertTrue(call("desk","/stays",null,200).isEmpty());
        var id=checkIn();
        call("desk","/stays",form(other,"sim-a"),409);
        var row=call("desk","/stays",null,200).get(0);
        assertEquals(id,row.path("id").asLong());
        assertTrue(row.path("admittedAt").asText().startsWith(today().toString()));
        assertEquals("SIM-A",row.path("documentNo").asText());
        for(String user:List.of("care","admin")){
            var staff=call(user,"/stays",null,200).get(0);
            assertFalse(staff.has("contactPhone") || staff.has("documentNo") || staff.has("contactName"));
        }
        assertEquals("FREE",call("desk","/beds",null,200).get(1).path("state").asText());
    }

    @Test void c09c12to16SameBedNewResidentKeepsOriginalHistory() throws Exception {
        long stay=checkIn();
        call("care","/records",entry(stay),200);
        String path="/stays/"+stay+"/discharge";
        call("desk",path,Map.of("settled",true),400);
        call("desk",path,Map.of(),400);
        call("care",path,checkout(),403);
        for(Object flag:List.of(false,"true",1)) {
            var bad=checkout();
            bad.put("movedOut",flag);
            call("desk",path,bad,400);
        }
        call("desk2","/stays",form(bed,"SIM-B"),409);
        call("desk",path,checkout(),200);
        assertEquals(1,sql.queryForObject("SELECT COUNT(*) FROM stay WHERE id=? AND settled_at IS NOT NULL AND discharged_by=?",Integer.class,stay,site+1));
        long second=call("desk","/stays",form(bed,"SIM-B"),200).asLong();
        assertNotEquals(stay,second);
        call("desk",path,checkout(),409);
        assertEquals(second,call("desk","/beds",null,200).get(0).get("stayId").asLong());
        var history=call("admin","/records",null,200);
        assertEquals(1,history.size());
        assertEquals(person,history.get(0).get("personId").asLong());
        assertEquals(stay,history.get(0).get("stayId").asLong());
        assertEquals(0,call("care","/records",null,200).size());
        var search=Map.of("documentNo","SIM-B","day",today().toString(),"forFamily",false);
        call("desk","/stays/"+stay+"/inquiry",search,403);
        assertTrue(call("desk","/stays/"+second+"/inquiry",search,200).isEmpty());
    }

    @Test void overviewHasDailyCountsOnlyAndKeepsOldPendingAcrossHandover() throws Exception {
        String endpoint="/records/overview";
        call(null,endpoint,null,401);
        for (String user : List.of("desk","care","family","elder")) call(user,endpoint,null,403);
        assertTrue(call("admin",endpoint,null,200).path("days").isEmpty());
        long stay=checkIn();
        var day=today();
        for (var at : List.of(day.minusDays(7).atTime(23,59,59), day.minusDays(6).atStartOfDay(),
                day.atStartOfDay(),day.atStartOfDay(),day.plusDays(1).atStartOfDay())) {
            sql.update("""
                INSERT INTO care_record(site_id,stay_id,author_id,kind,summary,happened_at,pending)
                VALUES(?,?,?,'散步','仅本院查看',?,?)
                """,site,stay,nurse,at,at.toLocalDate().isBefore(day.minusDays(6)));
        }
        var summary=call("admin",endpoint,null,200);
        assertEquals(day.toString(),summary.path("today").asText());
        var days=summary.path("days");
        assertEquals(2,days.size());
        assertEquals(day.minusDays(6).toString(),days.get(0).path("date").asText());
        assertEquals(1,days.get(0).path("count").asInt());
        assertEquals(2,days.get(1).path("count").asInt());
        assertFalse(summary.toString().contains("仅本院查看"));
        assertEquals(0,summary.get("pending").asLong());
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",site+7),200);
        assertEquals(1,call("admin",endpoint,null,200).get("pending").asLong());
        assertEquals(0,call("admin2",endpoint,null,200).get("pending").asLong());
        sql.update("UPDATE account SET role='admin', supervisor=1 WHERE site_id=?",site+1);
        var otherSite=call("north",endpoint,null,200);
        assertTrue(otherSite.path("days").isEmpty());
        assertEquals(0,otherSite.get("pending").asLong());
    }

    @Test void careCorrectionAuthorizationRevocationAndReassignment() throws Exception {
        long stay=checkIn();
        call("care2","/records",entry(stay),403);
        long id=call("care","/records",entry(stay),200).asLong();
        call("family","/records",null,403);
        assertTrue(call("family","/home",null,200).get("stay").isNull());
        call("desk",access(stay,site+6),grant("CARE"),200);
        var shared=call("family","/home",null,200);
        assertEquals(1,shared.get("records").size());
        assertFalse(shared.toString().contains("internalNote"));
        assertFalse(shared.toString().contains("仅供交班"));
        call("elder","/records/"+id+"/request",Map.of(),200);
        var change=new HashMap<>(entry(stay));
        change.remove("stayId");
        change.remove("requestId");
        change.put("summary","庭院散步");
        change.put("revision",0);
        change.put("expectedPending",true);
        change.put("reason","长者核对");
        call("care","/records/"+id+"/correct",change,200);
        call("care","/records/"+id+"/correct",change,409);
        var versions=call("admin","/records/"+id+"/history",null,200);
        assertEquals("庭院小坐",versions.get(0).get("summary").asText());
        assertEquals("庭院散步",call("family","/home",null,200).path("records").get(0).path("summary").asText());
        call("elder","/home/revoke",Map.of("stayId",stay),200);
        assertEquals(0,call("family","/home",null,200).get("records").size());
        call("admin","/staff/"+nurse+"/status",Map.of("active",false),409);
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",site+7),200);
        call("care","/records/"+id+"/history",null,403);
        call("admin","/staff/"+nurse+"/status",Map.of("active",false),200);
        call("care","/stays",null,401);
    }

    // REC-2：申请不会增加内容版本，旧更正表单也不能代办新申请。
    @Test void staleCorrectionCannotCloseNewResidentRequest() throws Exception {
        long stay=checkIn();
        var entry=entry(stay);
        String path="/records/"+call("care","/records",entry,200).asLong();
        var edit=new HashMap<>(entry);
        edit.remove("stayId");
        edit.remove("requestId");
        edit.put("revision",0);
        edit.put("reason","补充散步地点");
        edit.put("summary","在东院小坐");
        call("care",path+"/correct",edit,400);
        edit.put("expectedPending",false);
        call("elder",path+"/request",Map.of(),200);
        call("care",path+"/correct",edit,409);
        var pending=call("care","/records",null,200).get(0);
        assertTrue(pending.get("pending").asBoolean());
        assertEquals("长者本人申请核对",pending.get("issue").asText());
        assertEquals("庭院小坐",pending.get("summary").asText());
        assertEquals(0,pending.get("revision").asInt());
        assertTrue(call("care",path+"/history",null,200).isEmpty());
        edit.put("expectedPending",true);
        edit.put("reason","已与长者核实地点");
        call("care",path+"/correct",edit,200);
        var history=call("care",path+"/history",null,200);
        assertEquals(1,history.size());
        assertEquals("长者本人申请核对",history.get(0).get("issue").asText());
    }

    // REC-2：账号重置保留分工，只有获授权的主管可以在重新激活前接办。
    @Test void resetAuthorRoutesPendingReviewToSupervisorWithoutReassignment() throws Exception {
        long stay=checkIn();
        var entry=entry(stay);
        String path="/records/"+call("care","/records",entry,200).asLong();
        call("elder",path+"/request",Map.of(),200);
        assertEquals(0,call("admin","/records/overview",null,200).get("pending").asInt());
        call("admin","/accounts/"+nurse+"/invite",Map.of(),200);
        call("care","/records",null,401);
        assertTrue(call("admin","/records",null,200).get(0).get("canReview").asBoolean());
        assertEquals(1,call("admin","/records/overview",null,200).get("pending").asInt());
        assertFalse(call("admin2","/records",null,200).get(0).get("canReview").asBoolean());
        assertEquals(0,call("admin2","/records/overview",null,200).get("pending").asInt());
        var edit=new HashMap<>(entry);
        edit.remove("stayId");
        edit.remove("requestId");
        edit.put("revision",0);
        edit.put("expectedPending",true);
        edit.put("reason","已与长者核实，保留原内容");
        call("admin2",path+"/correct",edit,403);
        call("admin",path+"/correct",edit,200);
        var current=call("admin","/records",null,200).get(0);
        assertEquals(nurse,current.get("authorId").asLong());
        assertFalse(current.get("pending").asBoolean());
        assertTrue(current.get("canReport").asBoolean());
        assertEquals(0,call("admin","/records/overview",null,200).get("pending").asInt());
        var old=call("admin",path+"/history",null,200).get(0);
        assertEquals("admin",old.get("by").asText());
        assertEquals(edit.get("reason"),old.get("reason").asText());
        assertEquals("长者本人申请核对",old.get("issue").asText());
    }

    // REC-2：重新激活后主管的旧表单失权，仍在岗的原作者可读到待核实内容。
    @Test void authorReactivationHandsOpenReportBackToOriginalNurse() throws Exception {
        long stay=checkIn();
        var entry=entry(stay);
        String path="/records/"+call("care","/records",entry,200).asLong();
        var code=call("admin","/accounts/"+nurse+"/invite",Map.of(),200).get("code").asText();
        call("admin",path+"/report",Map.of("reason","核对散步地点"),200);
        assertTrue(call("admin","/records",null,200).get(0).get("canReview").asBoolean());
        activate("care",code,200);
        users.remove("care");
        assertFalse(call("admin","/records",null,200).get(0).get("canReview").asBoolean());
        assertEquals(0,call("admin","/records/overview",null,200).get("pending").asInt());
        assertEquals("核对散步地点",call("care","/records",null,200).get(0).get("issue").asText());
        var edit=new HashMap<>(entry);
        edit.remove("stayId");
        edit.remove("requestId");
        edit.put("revision",0);
        edit.put("expectedPending",true);
        edit.put("reason","与长者核实原记录无误");
        call("admin",path+"/correct",edit,403);
        call("care",path+"/correct",edit,200);
        assertEquals("核对散步地点",call("care",path+"/history",null,200).get(0).get("issue").asText());
    }

    @Test void onlyAdministratorReviewsAnOutstandingRequestAfterHandover() throws Exception {
        long stay=checkIn();
        long id=call("care","/records",entry(stay),200).asLong();
        String url="/records/"+id+"/correct";
        var change=new HashMap<>(entry(stay));
        change.remove("stayId");
        change.remove("requestId");
        change.put("summary","在庭院散步五分钟后休息");
        change.put("revision",0);
        change.put("expectedPending",true);
        change.put("reason","本人确认了散步时长");
        call("admin",url,change,403);
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",site+7),200);
        call("admin",url,change,403);
        call("elder","/records/"+id+"/request",Map.of(),200);
        assertTrue(call("admin","/records",null,200).get(0).get("canReview").asBoolean());
        call("care",url,change,403);
        call("care2",url,change,403);
        var blank=new HashMap<>(change);
        blank.put("reason"," ");
        call("admin",url,blank,400);
        call("admin",url,change,200);
        var current=call("admin","/records",null,200).get(0);
        assertEquals(nurse,current.get("authorId").asLong());
        assertEquals(change.get("summary"),current.get("summary").asText());
        assertFalse(current.get("pending").asBoolean());
        assertFalse(current.get("canReview").asBoolean());
        var old=call("admin","/records/"+id+"/history",null,200).get(0);
        assertEquals("庭院小坐",old.get("summary").asText());
        assertEquals("admin",old.get("by").asText());
        assertEquals(change.get("reason"),old.get("reason").asText());
        call("admin",url,change,403);
        call("elder","/records/"+id+"/request",Map.of(),200);
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        call("admin",url,change,409);
        change.put("revision",1);
        call("admin",url,change,200);
    }

    @Test void checkoutAndReadmissionDoNotCarryOverFamilyConsent() throws Exception {
        long first=checkIn();
        call("desk",access(first,site+6),grant("CARE"),200);
        call("care","/records",entry(first),200);
        call("desk","/stays/"+first+"/discharge",Map.of("settled",false),400);
        assertEquals(1,call("family","/home",null,200).get("records").size());
        call("desk","/stays/"+first+"/discharge",checkout(),200);
        assertTrue(call("family","/home",null,200).get("stay").isNull());
        var second=checkIn();
        assertNotEquals(first,second);
        assertTrue(call("family","/home",null,200).get("stay").isNull());
        call("desk",access(second,site+6),Map.of("scope","CARE","verified",true,"accessVersion",accessVersion(second,site+6)),200);
        call("elder","/home/revoke",Map.of("stayId",first),409);
        assertEquals(1,call("family","/home/permissions",null,200).size());
        call("desk","/home/permissions",null,403);
        assertTrue(call("family","/home",null,200).get("records").isEmpty());
        var all=call("admin","/stays",null,200);
        assertEquals(2,all.size());
        assertEquals(1,call("admin","/records",null,200).size());
        var log=call("admin","/audit",null,200);
        assertTrue(log.toString().contains("办理退住"));
    }

    @Test void simultaneousCareSubmissionsProduceOneRecordAndOneAuditEvenAfterCorrection() throws Exception {
        long stay = checkIn();
        var original = entry(stay);
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        long id;
        try {
            Callable<Long> submit = () -> {
                start.await(10,TimeUnit.SECONDS);
                return call("care","/records",original,200).asLong();
            };
            var first = pool.submit(submit);
            var second = pool.submit(submit);
            id = first.get(15,TimeUnit.SECONDS);
            assertEquals(id,second.get(15,TimeUnit.SECONDS).longValue());
        } finally {
            pool.shutdownNow();
        }

        var edit = new HashMap<>(original);
        edit.remove("stayId");
        edit.remove("requestId");
        edit.put("revision",0);
        edit.put("expectedPending",false);
        edit.put("reason","补充记录地点");
        edit.put("summary","在东院休息");
        call("care","/records/"+id+"/correct",edit,200);
        var retry = new HashMap<>(original);
        retry.put("requestId",original.get("requestId").toString().toUpperCase(Locale.ROOT));
        assertEquals(id,call("care","/records",retry,200).asLong());
        retry.put("summary",edit.get("summary"));
        call("care","/records",retry,409);
        retry.put("summary",original.get("summary"));
        retry.put("internalNote","交班内容不同");
        call("care","/records",retry,409);

        var records = call("care","/records",null,200);
        assertEquals(1,records.size());
        assertEquals("在东院休息",records.get(0).path("summary").asText());
        assertFalse(records.get(0).has("requestId") || records.get(0).has("requestFingerprint"));
        assertEquals(1,sql.queryForObject(
            "SELECT COUNT(*) FROM audit WHERE site_id=? AND actor_id=? AND action='登记护理'",Integer.class,site,nurse));
        var independent = new HashMap<>(original);
        independent.put("requestId",UUID.randomUUID().toString());
        assertNotEquals(id,call("care","/records",independent,200).asLong());
        assertEquals(2,call("care","/records",null,200).size());
    }

    @Test void careReceiptRequiresValidRequestCurrentAssignmentAndSameVisit() throws Exception {
        long stay = checkIn();
        var fields = new HashMap<>(entry(stay));
        var id = fields.remove("requestId");
        call("care","/records",fields,400);
        for (var invalid : List.of("", "x".repeat(80), "not-a-uuid")) {
            fields.put("requestId",invalid);
            call("care","/records",fields,400);
        }
        fields.put("requestId",id);
        String lookup = "/records/receipt?stayId="+stay+"&requestId="+id;
        call(null,lookup,null,401);
        call("desk",lookup,null,403);
        call("care","/records/receipt?stayId="+stay,null,400);
        call("care","/records/receipt?stayId="+stay+"&requestId=invalid",null,400);
        call("care","/records/receipt?requestId="+id,null,400);
        assertFalse(call("care",lookup,null,200).get("saved").asBoolean());
        long record = call("care","/records",fields,200).asLong();
        var receipt = call("care",lookup,null,200);
        assertTrue(receipt.get("saved").asBoolean());
        assertEquals(record,receipt.get("recordId").asLong());
        assertEquals(2,receipt.size());
        var differentStay = new HashMap<>(fields);
        differentStay.put("stayId",call("desk","/stays",form(other,"SIM-B"),200).asLong());
        call("care","/records",differentStay,409);
        var otherReceipt = call("care","/records/receipt?stayId="+differentStay.get("stayId")+"&requestId="+id,null,200);
        assertFalse(otherReceipt.get("saved").asBoolean());
        assertFalse(otherReceipt.hasNonNull("recordId"));
        call("care2","/records",fields,403);
        call("care2",lookup,null,403);
        sql.update("UPDATE account SET role='care' WHERE site_id=?",site+1);
        call("north","/records",fields,404);
        call("north",lookup,null,404);

        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",site+7),200);
        call("care","/records",fields,403);
        call("care",lookup,null,403);
        assertFalse(call("care2",lookup,null,200).get("saved").asBoolean());
        assertNotEquals(record,call("care2","/records",fields,200).asLong());
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        call("care2","/records",fields,403);
        call("care2",lookup,null,403);
        assertEquals(2,call("admin","/records",null,200).size());
    }

    @Test void invalidTimeAndWrongRolesCannotWrite() throws Exception {
        long stay=checkIn();
        var fields=new HashMap<>(entry(stay));
        fields.put("happenedAt","2000-01-01T00:00:00");
        call("care","/records",fields,400);
        fields.put("happenedAt","2099-01-01T00:00:00");
        call("care","/records",fields,400);
        call("desk","/records",entry(stay),403);
        call("care","/beds",null,403);
        call("family","/home/revoke",Map.of("stayId",stay),403);
        assertEquals(0,call("admin","/records",null,200).size());
        var session=login("desk");
        var response=mvc.perform(post("/api/logout").session(session)).andReturn().getResponse();
        assertEquals(403,response.getStatus());
        call("desk","/logout",Map.of(),200);
        assertTrue(session.isInvalid());
    }

    @Test void sameRoomLabelDoesNotGrantCrossSiteAccess() throws Exception {
        call(null,"/beds",null,401);
        var north=call("north","/beds",null,200);
        var south=call("desk","/beds",null,200);
        assertEquals(1,north.size());
        assertEquals(2,south.size());
        assertEquals(north.get(0).get("label"),south.get(0).get("label"));
        assertNotEquals(north.get(0).get("id"),south.get(0).get("id"));
        call("north","/stays",form(bed,"SIM-A"),404);
        var stay=checkIn();
        call("north","/stays/"+stay+"/discharge",checkout(),404);
        assertTrue(call("north","/stays",null,200).isEmpty());
        call("desk","/audit",null,403);
        call("admin","/rooms",Map.of("floor",2,"room","203","beds",3),200);
        call("admin","/rooms",Map.of("floor",2,"room","203","beds",3),409);
        assertEquals(5,call("desk","/beds",null,200).size());
    }

    @Test void c06c07c17c18c19CrossMidnightAndLateCheckoutWithTwoItems() throws Exception {
        String day=today().minusDays(1).toString();
        var form=form(bed,"SIM-A");
        form.put("admittedOn",day);
        long stay=call("desk","/stays",form,200).asLong();
        String home="/stays/"+stay;
        var care=new HashMap<>(entry(stay));
        care.put("happenedAt",day+"T23:50:00");
        call("care","/records",care,200);
        care.put("requestId",UUID.randomUUID().toString());
        care.put("happenedAt",today().plusDays(1)+"T09:00:00");
        call("care","/records",care,400);
        assertEquals(1,call("care","/records",null,200).size());
        var search=new HashMap<String,Object>(Map.of("documentNo","SIM-A","day",today().toString(),"forFamily",false));
        assertTrue(call("desk",home+"/inquiry",search,200).isEmpty());
        search.put("day",day);
        var result=call("desk",home+"/inquiry",search,200);
        assertEquals(1,result.size());
        assertEquals(day+"T23:50:00",result.get(0).get("happenedAt").asText());
        assertEquals("care",result.get(0).get("author").asText());
        var data=checkout();
        data.put("movedOutOn",day);
        data.put("hasDifferences",true);
        call("desk",home+"/discharge",data,400);
        var row=Map.of("item","床费","amount",20,"transferred",true);
        var next=new HashMap<String,Object>(Map.of("item","护理费","transferred",true));
        data.put("differences",List.of(row,next));
        call("desk",home+"/discharge",data,400);
        next.put("amount",30.001);
        call("desk",home+"/discharge",data,400);
        next.put("amount",30);
        next.put("transferred",false);
        call("desk",home+"/discharge",data,400);
        next.put("transferred",true);
        data.put("checked",false);
        call("desk",home+"/discharge",data,400);
        assertEquals(0,sql.queryForObject("SELECT COUNT(*) FROM stay_difference WHERE site_id=?",Integer.class,site));
        assertEquals("OCCUPIED",call("desk","/beds",null,200).get(0).path("state").asText());
        data.put("checked",true);
        call("desk",home+"/discharge",data,200);
        var closed=call("desk","/stays",null,200).get(0);
        assertEquals(day,closed.path("movedOutOn").asText());
        assertTrue(closed.path("dischargedAt").asText().startsWith(today().toString()));
        assertEquals("FREE",call("desk","/beds",null,200).get(0).path("state").asText());
        var bills=call("desk",home+"/differences",null,200);
        assertEquals(2,bills.size());
        assertEquals(20,bills.get(0).path("amount").asInt());
        assertEquals(30,bills.get(1).path("amount").asInt());
        assertTrue(bills.get(1).path("transferred").asBoolean());
        call("care",home+"/differences",null,403);
        call("north",home+"/differences",null,404);
    }

    private Map<String,Object> admissionOn(long selected, String document, LocalDate day) {
        var fields=form(selected,document);
        fields.put("admittedOn",day.toString());
        return fields;
    }

    @Test void earlierMoveOutDoesNotFreeBedUntilCheckoutForEitherBedOrPerson() throws Exception {
        var yesterday=today().minusDays(1);
        long previous=call("desk","/stays",admissionOn(bed,"SIM-A",yesterday.minusDays(1)),200).asLong();
        var departure=checkout();
        departure.put("movedOutOn",yesterday.toString());
        call("desk","/stays/"+previous+"/discharge",departure,200);

        call("desk","/stays",admissionOn(bed,"SIM-B",yesterday),400);
        call("desk","/stays",admissionOn(other,"SIM-A",yesterday),400);
        assertEquals(1,sql.queryForObject("SELECT COUNT(*) FROM person WHERE site_id=?",Integer.class,site));
        assertEquals(1,call("desk","/stays",null,200).size());
        assertEquals("FREE",call("desk","/beds",null,200).get(0).path("state").asText());
        // 无关床位和档案仍能补录，原床办结当天即可入住。
        call("desk","/stays",admissionOn(other,"SIM-C",yesterday),200);
        long next=call("desk","/stays",form(bed,"SIM-B"),200).asLong();
        var start=LocalDateTime.parse(listedStay("desk",next).path("admittedAt").asText());
        var end=LocalDateTime.parse(listedStay("desk",previous).path("dischargedAt").asText());
        assertFalse(start.isBefore(end));
    }

    @Test void sameDayBackfillUsesLaterOfPersonAndBedCheckoutTimes() throws Exception {
        var day=today().minusDays(1);
        // 两人分别于昨日 10:30、17:30 办结。仅回拨本用例两条模拟入住单。
        for (long selected : new long[]{bed,other}) {
            String document=selected==bed ? "SIM-A" : "SIM-B";
            long id=call("desk","/stays",admissionOn(selected,document,day.minusDays(1)),200).asLong();
            call("desk","/stays/"+id+"/discharge",checkout(),200);
            var end=day.atTime(selected==bed ? 10 : 17,30);
            assertEquals(1,sql.update("""
                UPDATE stay SET discharged_at=?,settled_at=?,moved_out_on=? WHERE site_id=? AND id=?
                """,end,end,day,site,id));
        }
        // 两人换床再住，一单受床位限制，另一单受长者自己的退住记录限制。
        long first=call("desk","/stays",admissionOn(other,"SIM-A",day),200).asLong();
        long second=call("desk","/stays",admissionOn(bed,"SIM-B",day),200).asLong();
        for (long id : List.of(first,second))
            assertEquals(day.atTime(17,30),LocalDateTime.parse(listedStay("desk",id).path("admittedAt").asText()));
    }

    @Test void careAtMidnightAfterMoveOutBlocksCheckoutWithoutClosingAccessOrPostingDifferences() throws Exception {
        var yesterday=today().minusDays(1);
        long stay=call("desk","/stays",admissionOn(bed,"SIM-A",yesterday),200).asLong();
        call("desk",access(stay,site+6),grant("CARE"),200);
        var care=new HashMap<>(entry(stay));
        care.put("happenedAt",today()+"T00:00:00");
        call("care","/records",care,200);
        var departure=checkout();
        departure.put("movedOutOn",yesterday.toString());
        departure.put("hasDifferences",true);
        departure.put("differences",List.of(Map.of("item","床费","amount",20,"transferred",true)));
        String path="/stays/"+stay+"/discharge";
        call("desk",path,departure,409);
        assertEquals(stay,call("family","/home",null,200).path("stay").path("id").asLong());
        assertEquals(stay,call("desk","/beds",null,200).get(0).path("stayId").asLong());
        assertEquals(0,sql.queryForObject("SELECT COUNT(*) FROM stay_difference WHERE site_id=?",Integer.class,site));
        departure.put("movedOutOn",today().toString());
        call("desk",path,departure,200);
        assertEquals(1,call("desk","/stays/"+stay+"/differences",null,200).size());
        assertEquals(1,call("admin","/records",null,200).size());
    }

    @Test void unreturnedOutingBlocksDischargeAndStaysVisibleUntilActualReturn() throws Exception {
        long stay=checkIn();
        call("elder","/outings",outing(stay),200);
        String action=outingAction(latestOuting("desk").path("id").asLong());
        call("admin",action,Map.of("action","APPROVE"),200);
        call("desk",action,Map.of("action","LEAVE"),200);
        String path="/stays/"+stay+"/discharge";
        call("desk",path,checkout(),409);
        var away=latestOuting("desk");
        assertEquals("AWAY",away.path("state").asText());
        assertFalse(away.hasNonNull("returnedAt"));
        assertEquals(stay,call("desk","/beds",null,200).get(0).path("stayId").asLong());
        call("desk",action,Map.of("action","RETURN"),200);
        call("desk",path,checkout(),200);
        assertEquals("FREE",call("desk","/beds",null,200).get(0).path("state").asText());
    }

    @Test void parallelDepartureAndCheckoutCannotBothCommit() throws Exception {
        long stay=checkIn();
        call("elder","/outings",outing(stay),200);
        String action=outingAction(latestOuting("desk").path("id").asLong());
        call("admin",action,Map.of("action","APPROVE"),200);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var barrier=new CyclicBarrier(2);
            var leave=pool.submit(()->racePost("desk",action,Map.of("action","LEAVE"),barrier));
            var discharge=pool.submit(()->racePost("desk2","/stays/"+stay+"/discharge",checkout(),barrier));
            int left=leave.get(15,TimeUnit.SECONDS);
            int closed=discharge.get(15,TimeUnit.SECONDS);
            assertTrue(left==200 && closed==409 || left==409 && closed==200);
            var current=call("desk","/beds",null,200).get(0);
            assertEquals(left==200,current.path("away").asBoolean());
            assertEquals(closed==200 ? "FREE" : "OCCUPIED",current.path("state").asText());
        } finally { pool.shutdownNow(); }
    }

    @Test void c08c10c11c22InquiryFollowsEpisodeAndCallback() throws Exception {
        long old=checkIn();
        String url="/stays/"+old;
        call("care","/records",entry(old),200);
        call("desk",url+"/discharge",checkout(),200);
        long another=call("desk","/stays",form(bed,"SIM-B"),200).asLong();
        call("care","/records",entry(another),200);
        var readmit=form(other,"SIM-A");
        readmit.put("contactName","林丁");
        readmit.put("level","失能");
        long current=call("desk","/stays",readmit,200).asLong();
        assertNotEquals(current,old);
        var now=new HashMap<>(entry(current));
        now.put("kind","饮水");
        call("care","/records",now,200);
        var stays=call("desk","/stays",null,200);
        assertEquals("自理",stays.get(2).get("level").asText());
        assertEquals("失能",stays.get(0).get("level").asText());
        var query=new HashMap<String,Object>(Map.of("documentNo","SIM-A","day",today().toString(),
                "forFamily",true,"contactName","林丙","callbackPhone","00000000001","callbackConfirmed",true));
        String inquiry=url+"/inquiry";
        var result=call("desk",inquiry,query,200);
        assertEquals(1,result.size());
        assertEquals(3,result.get(0).size());
        assertEquals("散步",result.get(0).get("kind").asText());
        assertTrue(result.get(0).has("happenedAt") && result.get(0).has("author"));
        call("desk","/stays/"+current+"/inquiry",query,403);
        call("desk","/records",null,403);
        call("north",inquiry,query,404);
        call("admin",inquiry,query,403);
        query.put("contactName","林丁");
        call("desk",inquiry,query,403);
        query.put("contactName","林丙");
        query.put("callbackConfirmed",false);
        call("desk",inquiry,query,403);
        query.put("callbackConfirmed",true);
        query.put("callbackPhone","00000000002");
        call("desk",inquiry,query,403);
        var change=new HashMap<String,Object>(Map.of("phone","00000000002","identityChecked",true,
                "residentConfirmed",true,"numberVerified",true));
        for(String key:List.of("identityChecked","residentConfirmed","numberVerified")) {
            change.put(key,false);
            call("desk",url+"/phone",change,400);
            change.put(key,true);
        }
        call("north",url+"/phone",change,404);
        call("care",url+"/phone",change,403);
        call("desk",inquiry,query,403);
        call("desk",url+"/phone",change,200);
        call("desk",inquiry,query,200);
        query.put("callbackPhone","00000000001");
        call("desk",inquiry,query,403);
        assertFalse(call("admin","/audit",null,200).toString().contains("00000000002"));
    }

    @Test void c20c21DisputedHistoryNeedsExplicitLocalSupervisor() throws Exception {
        long stay=checkIn();
        long id=call("care","/records",entry(stay),200).asLong();
        String url="/records/"+id;
        var reason=Map.of("reason","家属来电核对项目");
        call("admin",url+"/report",reason,403);
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",site+7),200);
        var correction=new HashMap<>(entry(stay));
        correction.remove("stayId");
        correction.remove("requestId");
        correction.put("kind","陪同散步");
        correction.put("reason","核查交班本，更新项目");
        correction.put("revision",0);
        correction.put("expectedPending",true);
        call("care2",url+"/correct",correction,403);
        call("admin2",url+"/report",reason,403);
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        assertTrue(call("admin","/records",null,200).get(0).path("canReport").asBoolean());
        call("admin",url+"/report",reason,200);
        call("admin",url+"/report",reason,409);
        call("admin2",url+"/correct",correction,403);
        assertFalse(call("admin2","/records",null,200).get(0).path("canReview").asBoolean());
        assertTrue(call("admin",url+"/history",null,200).isEmpty());
        call("admin",url+"/correct",correction,200);
        var old=call("admin",url+"/history",null,200).get(0);
        assertEquals("散步",old.get("kind").asText());
        assertEquals("家属来电核对项目",old.get("issue").asText());
        assertEquals("核查交班本，更新项目",old.get("reason").asText());
        assertEquals("admin",old.get("by").asText());
        assertTrue(old.has("changedAt"));
        var current=call("admin","/records",null,200).get(0);
        assertEquals(1,current.path("revision").asInt());
        assertEquals(nurse,current.get("authorId").asLong());
        assertEquals("陪同散步",current.get("kind").asText());
    }

    @Test void restartKeepsChangedNumberAndRevokedAuthorization() throws Exception {
        long id=checkIn();
        assertTrue(call("admin","/me",null,200).path("supervisor").asBoolean());
        call("desk","/stays/"+id+"/phone",Map.of("phone","00000000002","identityChecked",true,
                "residentConfirmed",true,"numberVerified",true),200);
        sql.update("UPDATE account SET supervisor=FALSE WHERE site_id=? AND role='admin'",site);
        upgrade.run(null);
        assertFalse(call("admin","/me",null,200).path("supervisor").asBoolean());
        var rows=call("desk","/stays",null,200);
        assertEquals(1,rows.size());
        assertEquals("00000000002",rows.get(0).path("contactPhone").asText());
    }

    @Test void dischargeTransfersPendingRequestToLocalSupervisorEvenWithoutReassignment() throws Exception {
        long stay=checkIn();
        var original=entry(stay);
        long id=call("care","/records",original,200).asLong();
        String path="/records/"+id;
        var edit=new HashMap<>(original);
        edit.remove("stayId");
        edit.remove("requestId");
        edit.put("revision",0);
        edit.put("expectedPending",true);
        edit.put("reason","退住后核对原记录，确认服务内容");
        call("elder",path+"/request",Map.of(),200);
        assertFalse(call("admin","/records",null,200).get(0).get("canReview").asBoolean());
        assertEquals(0,call("admin","/records/overview",null,200).get("pending").asLong());
        call("admin",path+"/correct",edit,403);

        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        var pending=call("admin","/records",null,200).get(0);
        assertTrue(pending.get("canReview").asBoolean());
        assertFalse(pending.get("canReport").asBoolean());
        assertEquals(1,call("admin","/records/overview",null,200).get("pending").asLong());
        assertEquals(0,call("admin2","/records/overview",null,200).get("pending").asLong());
        call("care",path+"/correct",edit,403);
        call("admin2",path+"/correct",edit,403);
        sql.update("UPDATE account SET role='admin', supervisor=1 WHERE site_id=?",site+1);
        call("north",path+"/correct",edit,404);
        assertEquals(0,call("north","/records/overview",null,200).get("pending").asLong());
        assertTrue(call("admin",path+"/history",null,200).isEmpty());
        call("admin",path+"/correct",edit,200);
        assertEquals(0,call("admin","/records/overview",null,200).get("pending").asLong());
        assertEquals(nurse,call("admin","/records",null,200).get(0).get("authorId").asLong());
        var before=call("admin",path+"/history",null,200).get(0);
        assertEquals("长者本人申请核对",before.get("issue").asText());
        assertEquals(edit.get("reason"),before.get("reason").asText());
    }

    @Test void postDischargeReportDoesNotRequireDisablingOriginalCaregiver() throws Exception {
        long stay=checkIn();
        long id=call("care","/records",entry(stay),200).asLong();
        String path="/records/"+id;
        var reason=Map.of("reason","长者来电核对项目");
        call("admin",path+"/report",reason,403);
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        assertTrue(call("admin","/records",null,200).get(0).get("canReport").asBoolean());
        assertFalse(call("admin2","/records",null,200).get(0).get("canReport").asBoolean());
        call("admin2",path+"/report",reason,403);
        call("elder",path+"/request",Map.of(),403);
        call("admin",path+"/report",reason,200);
        call("admin",path+"/report",reason,409);
        assertTrue(call("admin","/records",null,200).get(0).get("canReview").asBoolean());
    }

    @Test void inactiveAuthorAfterDischargeStillAllowsSupervisorReview() throws Exception {
        long stay=checkIn();
        var original=entry(stay);
        long id=call("care","/records",original,200).asLong();
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        call("admin","/staff/"+nurse+"/status",Map.of("active",false),200);
        call("admin","/records/"+id+"/report",Map.of("reason","长者对服务时间有疑问"),200);
        // 复核保持原服务时间，避免在退住后跨秒生成新的护理时间。
        var edit=new HashMap<>(original);
        edit.remove("stayId");
        edit.remove("requestId");
        edit.put("reason","核实后维持原时间");
        edit.put("revision",0);
        edit.put("expectedPending",true);
        var otherDay=new HashMap<>(edit);
        otherDay.put("happenedAt",today().plusDays(1)+"T00:00:00");
        call("admin","/records/"+id+"/correct",otherDay,400);
        call("admin","/records/"+id+"/correct",edit,200);
        assertEquals(1,call("admin","/records/"+id+"/history",null,200).size());
    }

    private String access(long stay,long account) { return "/stays/"+stay+"/access/"+account; }
    private Map<String,Object> grant(String scope) {
        return Map.of("scope",scope,"verified",true,"accessVersion",0);
    }
    private long accessVersion(long stay,long account) throws Exception {
        for (var row:call("desk","/stays/"+stay+"/access",null,200).path("families")) {
            if (row.path("id").asLong()==account) return row.required("accessVersion").asLong();
        }
        throw new AssertionError("未能读取关联家属版本");
    }

    @Test void staleDeskMayNotUndoRevocationEvenIfTheScopeLooksUnchanged() throws Exception {
        long stay=checkIn(), recipient=site+6;
        String url=access(stay,recipient);
        var unverifiedVersion=Map.of("scope","CARE","verified",true);
        call("desk",url,unverifiedVersion,400);
        call("desk",url+"/unlink",Map.of("verified",true),400);
        call("desk",url,Map.of("scope","PROFILE","verified",true,"accessVersion",-1),400);
        assertEquals(0,accessVersion(stay,recipient));
        call("desk",url,grant("PROFILE"),200);
        long before=accessVersion(stay,recipient);
        call("elder","/home/revoke",Map.of("stayId",stay),200);
        long after=accessVersion(stay,recipient);
        assertTrue(after>before);
        call("desk",url,grant("CARE"),409);
        call("desk",url,Map.of("scope","CARE","verified",true,"accessVersion",before),409);
        call("desk",url+"/unlink",Map.of("verified",true,"accessVersion",before),409);
        assertTrue(call("family","/home",null,200).path("stay").isNull());
        assertEquals(after,accessVersion(stay,recipient));
        call("desk",url,Map.of("scope","PROFILE","verified",true,"accessVersion",after),200);
        assertEquals("PROFILE",call("family","/home",null,200).path("scope").asText());
    }
    private long userId(String prefix) {
        return sql.queryForObject("SELECT id FROM account WHERE site_id=? AND username=?",Long.class,site,prefix+site);
    }

    private JsonNode activate(String user,String code,int status) throws Exception {
        return call(null,"/activate",Map.of("username",user+site,"code",code,"password",password),status);
    }

    @Test void onboardingResetAndEmployeeControls() throws Exception {
        var employee=Map.of("username","newworker"+site,"name","模拟丙","role","desk","supervisor",false);
        call("desk","/accounts/staff",employee,403);
        call("admin","/accounts/staff",Map.of("username","tester","name","模拟丙","role","desk","supervisor",false),400);
        call("admin","/accounts/staff",Map.of("username","worker"+site,"name","模拟丙","role","desk","supervisor",true),400);
        String old=call("admin","/accounts/staff",employee,200).get("code").asText();
        String url="/accounts/"+userId("newworker");
        call("admin","/accounts/staff",employee,409);
        var output=call("admin","/accounts",null,200).toString();
        assertFalse(output.contains(old) || output.contains("password") || output.contains("digest"));
        var second=call("admin",url+"/invite",Map.of(),200).get("code").asText();
        activate("newworker",old,400);
        sql.update("UPDATE account_invitation SET expires_at=NOW() WHERE site_id=?",site);
        activate("newworker",second,400);
        var valid=call("admin",url+"/invite",Map.of(),200).get("code").asText();
        call(null,"/activate",Map.of("username","newworker"+site,"code",valid,"password","short"),400);
        activate("newworker",valid,200);
        activate("newworker",valid,400);
        call("newworker","/beds",null,200);
        call("admin",url+"/sessions/revoke",Map.of(),200);
        call("newworker","/me",null,401);
        users.remove("newworker");
        call("newworker","/me",null,200);
        call("admin",url+"/position",Map.of("role","admin","supervisor",true),200);
        call("newworker","/me",null,401);
        users.remove("newworker");
        assertTrue(call("newworker","/me",null,200).get("supervisor").asBoolean());
        call("admin",url+"/invite",Map.of(),200);
        call("newworker","/me",null,401);
        call(null,"/login",Map.of("username","newworker"+site,"password",password),401);
        assertFalse(call("admin","/audit",null,200).toString().contains(valid));
    }

    @Test void cannotLockSelfOutMoveAssignedNurseOrEditOtherSite() throws Exception {
        checkIn();
        call("admin","/accounts/"+(site+4)+"/status",Map.of("active",false),403);
        call("admin","/accounts/"+(site+4)+"/invite",Map.of(),403);
        call("admin","/accounts/"+(site+8)+"/sessions/revoke",Map.of(),404);
        call("admin","/accounts/"+nurse+"/position",Map.of("role","desk","supervisor",false),409);
        call("admin","/accounts/"+nurse+"/status",Map.of("active",false),409);
        call("admin","/accounts/"+(site+5)+"/position",Map.of("role","desk","supervisor",false),403);
        call("care","/accounts",null,403);
        assertFalse(call("admin","/accounts",null,200).toString().contains("north"+site));
    }

    @Test void twoRelativesHaveIndependentScopesAndRevocation() throws Exception {
        long stay=checkIn();
        call("care","/records",entry(stay),200);
        String path="/stays/"+stay;
        call("desk",path+"/share",Map.of("enabled",true),400);
        call("care",path+"/access",null,403);
        call("desk",path+"/elder",Map.of("username","duplicate"+site,"verified",true),409);
        var family=Map.of("username","child"+site,"name","模拟子女","kinship","女儿","existing",false,"verified",true);
        var code=call("desk",path+"/families",family,200).get("code").asText();
        long child=userId("child");
        call("desk",access(stay,child),grant("CARE"),409);
        String next=call("desk",access(stay,child)+"/invite",Map.of("verified",true),200).get("code").asText();
        activate("child",code,400);
        activate("child",next,200);
        call("desk",access(stay,child)+"/invite",Map.of("verified",true),403);
        assertTrue(call("child","/home",null,200).get("stay").isNull());
        call("desk",access(stay,child),Map.of("scope","CARE","verified",false,"accessVersion",0),400);
        call("desk",access(stay,site+8),grant("CARE"),404);
        call("desk",access(stay,child),grant("PROFILE"),200);
        call("desk",access(stay,site+6),grant("CARE"),200);
        var profile=call("child","/home",null,200);
        assertEquals("PROFILE",profile.get("scope").asText());
        assertEquals(0,profile.get("records").size());
        assertEquals(0,profile.get("grants").size());
        assertEquals(1,call("family","/home",null,200).get("records").size());
        assertEquals(2,call("elder","/home",null,200).get("grants").size());
        call("elder","/home/revoke",Map.of("stayId",stay,"accountId",site+6),200);
        assertTrue(call("family","/home",null,200).get("stay").isNull());
        assertEquals(1,call("child","/home",null,200).get("residents").size());
        call("desk",access(stay,child)+"/unlink",Map.of("verified",true,"accessVersion",accessVersion(stay,child)),200);
        assertTrue(call("child","/home",null,200).get("stay").isNull());
        call("desk",access(stay,child),grant("CARE"),404);
    }

    @Test void legacyEnrollmentAndMultipleResidents() throws Exception {
        long first=checkIn();
        var data=form(other,"SIM-NEW");
        data.put("name","模拟第二人");
        long second=call("desk","/stays",data,200).asLong();
        String path="/stays/"+second;
        // Reproduce a pre-upgrade in-house record with no login. No invitation was issued.
        assertEquals(1,sql.update("""
            DELETE FROM account WHERE site_id=? AND role='elder' AND NOT activated
              AND person_id=(SELECT person_id FROM stay WHERE site_id=? AND id=?)
            """,site,site,second));
        assertEquals("NONE",listedStay("desk",second).path("elderAccountStatus").asText());
        assertFalse(call("desk",path+"/access",null,200).hasNonNull("elder"));
        var body=Map.of("username","newelder"+site,"verified",true);
        call("care",path+"/elder",body,403);
        String code=call("desk",path+"/elder",body,200).get("code").asText();
        activate("newelder",code,200);
        assertEquals(second,call("newelder","/home",null,200).get("stay").get("id").asLong());
        call("desk",access(first,site+6),grant("CARE"),200);
        call("desk",access(second,site+6),grant("CARE"),404);
        var relation=Map.of("username","family"+site,"name","模拟乙","kinship","儿子","existing",true,"verified",true);
        call("desk",path+"/families",relation,400);
        var verified=Map.of("username","family"+site,"name","family","kinship","儿子","existing",true,"verified",true);
        call("desk",path+"/families",verified,200);
        call("desk",path+"/families",verified,409);
        call("desk",access(second,site+6),grant("PROFILE"),200);
        var home=call("family","/home?stayId="+second,null,200);
        assertEquals(2,home.get("residents").size());
        assertEquals(second,home.get("stay").get("id").asLong());
        call("desk",path+"/discharge",checkout(),200);
        var expired=call("family","/home?stayId="+second,null,200);
        assertTrue(expired.get("stay").isNull());
        assertEquals(1,expired.get("residents").size());
        call("desk",access(second,site+6),grant("CARE"),409);
        call("admin","/accounts/"+(site+6)+"/status",Map.of("active",false),200);
        call("admin","/accounts/"+(site+6)+"/status",Map.of("active",true),200);
        call("family","/home",null,401);
        users.remove("family");
        assertTrue(call("family","/home",null,200).get("stay").isNull());
    }

    private JsonNode listedStay(String operator,long id) throws Exception {
        for (var row : call(operator,"/stays",null,200)) {
            if (row.path("id").asLong()==id) return row;
        }
        throw new AssertionError("Missing stay "+id);
    }

    @Test void deskCanFindDeferredEnrollmentAndDistinguishExpiredFirstInviteFromReset() throws Exception {
        long id=call("desk","/stays",form(other,"SIM-DEFER"),200).asLong();
        String path="/stays/"+id;
        String key="elderAccountStatus";
        var verified=Map.of("verified",true);
        var account=Map.of("username","deferred"+site,"verified",true);
        var row=listedStay("desk",id);
        assertEquals("UNISSUED",row.path(key).asText());
        assertFalse(row.path("shared").asBoolean(true));
        var summary=call("desk",path+"/access",null,200);
        assertTrue(summary.path("families").isEmpty());
        var holder=summary.get("elder");
        assertFalse(holder.path("firstInviteIssued").asBoolean(true));
        assertFalse(holder.path("activated").asBoolean(true));
        var username=holder.get("username").asText();
        assertTrue(username.matches("[1-9][0-9]{8}"));
        var password=UUID.randomUUID().toString();
        call(null,"/login",Map.of("username",username,"password",password),401);
        call(null,"/activate",Map.of("username",username,"code","unissued","password",password),400);
        call("desk",path+"/elder",account,409);
        long uid=holder.get("id").asLong();
        String resend=access(id,uid)+"/invite";
        call("care",resend,verified,403);
        call("desk",resend,Map.of("verified",false),400);
        assertEquals(0,sql.queryForObject("SELECT COUNT(*) FROM account_invitation WHERE site_id=? AND account_id=?",Integer.class,site,uid));
        call("desk",resend,verified,200);
        var pending=listedStay("desk",id);
        assertEquals("PENDING",pending.path(key).asText());
        for (String field : List.of("username","code","digest","passwordHash","expiresAt","accountId"))
            assertFalse(pending.has(field));
        assertFalse(call("desk",path+"/access",null,200).path("elder").path("firstInviteExpired").asBoolean(true));
        sql.update("UPDATE account_invitation SET expires_at=NOW() WHERE site_id=? AND account_id=?",site,uid);
        assertEquals("EXPIRED",listedStay("desk",id).path(key).asText());
        assertTrue(call("desk",path+"/access",null,200).path("elder").path("firstInviteExpired").asBoolean());
        var ticket=call("desk",resend,verified,200);
        assertEquals("PENDING",listedStay("desk",id).path(key).asText());
        call(null,"/activate",Map.of("username",username,"code",ticket.get("code").asText(),"password",password),200);
        var self=call(null,"/login",Map.of("username",username,"password",password),200);
        assertEquals(uid,self.path("id").asLong());
        assertEquals("elder",self.path("role").asText());
        assertFalse(self.has("personId"));
        assertEquals(row.path("personId").asLong(),sql.queryForObject(
                "SELECT person_id FROM account WHERE site_id=? AND id=?",Long.class,site,uid));
        assertEquals("ACTIVE",listedStay("desk",id).path(key).asText());
        assertFalse(call("desk",path+"/access",null,200).path("elder").has("firstInviteExpired"));
        call("admin","/accounts/"+uid+"/invite",Map.of(),200);
        assertEquals("RESET",listedStay("desk",id).path(key).asText());
        call("desk",resend,verified,409);
        call("admin","/accounts/"+uid+"/status",Map.of("active",false),200);
        assertEquals("DISABLED",listedStay("desk",id).path(key).asText());
        call("desk",resend,verified,409);
        call("admin","/accounts/"+uid+"/status",Map.of("active",true),200);
        assertEquals("RESET",listedStay("desk",id).path(key).asText());
    }

    @Test void onlyLocalDeskSeesAccountStatusOnCurrentStayEvenForIdenticalNames() throws Exception {
        long first=checkIn();
        long namesake=call("desk","/stays",form(other,"SIM-NAMESAKE"),200).asLong();
        String key="elderAccountStatus";
        assertEquals("ACTIVE",listedStay("desk",first).path(key).asText());
        assertEquals("UNISSUED",listedStay("desk",namesake).path(key).asText());
        assertFalse(listedStay("admin",first).has(key));
        assertFalse(listedStay("care",first).has(key));
        assertTrue(call("north","/stays",null,200).isEmpty());
        call("north","/stays/"+first+"/access",null,404);
        call("desk","/stays/"+first+"/discharge",checkout(),200);
        assertFalse(listedStay("desk",first).has(key));
        long second=checkIn();
        assertFalse(listedStay("desk",first).has(key));
        assertEquals("ACTIVE",listedStay("desk",second).path(key).asText());
        assertEquals(3,call("desk","/stays",null,200).size());
    }

    @Test void readmissionRetainsExistingElderAndNeverReissuesAnInvitation() throws Exception {
        var data=form(bed,"SIM-REUSE");
        long current=call("desk","/stays",data,200).asLong();
        var original=call("desk","/stays/"+current+"/access",null,200).get("elder");
        long account=original.get("id").asLong();
        var adminPath="/accounts/"+account;
        var password=UUID.randomUUID().toString();
        var username=original.get("username").asText();
        String code="";
        for (String state:List.of("UNISSUED","PENDING","ACTIVE","RESET","DISABLED")) {
            switch (state) {
                case "PENDING" -> code=call("desk",access(current,account)+"/invite",Map.of("verified",true),200).get("code").asText();
                case "ACTIVE" -> call(null,"/activate",Map.of("username",username,"code",code,"password",password),200);
                case "RESET" -> call("admin",adminPath+"/invite",Map.of(),200);
                case "DISABLED" -> call("admin",adminPath+"/status",Map.of("active",false),200);
            }
            call("desk","/stays/"+current+"/discharge",checkout(),200);
            current=call("desk","/stays",data,200).asLong();
            var same=call("desk","/stays/"+current+"/access",null,200).get("elder");
            assertEquals(account,same.get("id").asLong());
            assertEquals(username,same.get("username").asText());
            assertEquals(state,listedStay("desk",current).path("elderAccountStatus").asText());
            if ("ACTIVE".equals(state)) call(null,"/login",Map.of("username",username,"password",password),200);
        }
        assertEquals(1,sql.queryForObject("SELECT COUNT(*) FROM account WHERE site_id=? AND role='elder' AND username=?",Integer.class,site,username));
    }

    @Test void rollingBackAdmissionRemovesThePrecreatedAccount(@Autowired org.springframework.transaction.PlatformTransactionManager manager)
            throws Exception {
        var transaction=manager.getTransaction(new org.springframework.transaction.support.DefaultTransactionDefinition());
        String query="SELECT COUNT(*) FROM account WHERE site_id=? AND role='elder'";
        int before=sql.queryForObject(query,Integer.class,site);
        try {
            call("desk","/stays",form(bed,"SIM-ROLLBACK"),200);
            assertEquals(before+1,sql.queryForObject(query,Integer.class,site));
        } finally {
            manager.rollback(transaction);
        }
        assertEquals(before,sql.queryForObject(query,Integer.class,site));
        assertEquals(0,sql.queryForObject("SELECT COUNT(*) FROM person WHERE site_id=? AND document_no='SIM-ROLLBACK'",Integer.class,site));
        assertTrue(call("desk","/stays",null,200).isEmpty());
    }

    @Test void changePasswordAndThrottleFailedLogins() throws Exception {
        String replacement=UUID.randomUUID().toString();
        call("desk","/password",Map.of("original","wrong","password",replacement),400);
        call("desk","/password",Map.of("original",password,"password",replacement),200);
        call(null,"/login",Map.of("username","desk"+site,"password",password),401);
        call(null,"/login",Map.of("username","desk"+site,"password",replacement),200);
        for (int n=0;n<9;n++) {
            call(null,"/login",Map.of("username","unknown"+site,"password",password),n<8?401:429);
        }
    }

    @Test void resettingAnExistingRelativeIsLimitedToAdministratorAndNeverRestoresAccess() throws Exception {
        long stay=checkIn();
        long family=site+6;
        call("desk",access(stay,family),grant("CARE"),200);
        String token=call("admin","/accounts/"+family+"/invite",Map.of(),200).get("code").asText();
        call("desk",access(stay,family)+"/invite",Map.of("verified",true),409);
        call("desk",access(stay,family),grant("PROFILE"),409);
        activate("family",token,200);
        assertTrue(call("family","/home",null,200).get("stay").isNull());
    }

    @Test void invitationIsNotAnActiveNursingAssignment() throws Exception {
        long stay=checkIn();
        var worker=Map.of("username","learner"+site,"name","模拟学员","role","care","supervisor",false);
        var token=call("admin","/accounts/staff",worker,200).get("code").asText();
        long id=userId("learner");
        assertFalse(call("desk","/staff",null,200).toString().contains("模拟学员"));
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",id),400);
        call("admin","/staff/"+id+"/status",Map.of("active",false),200);
        call("admin","/accounts/"+id+"/status",Map.of("active",true),200);
        activate("learner",token,400);
        var code=call("admin","/accounts/"+id+"/invite",Map.of(),200).get("code").asText();
        activate("learner",code,200);
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",id),200);
    }

    private Map<String,String> lunch() {
        return Map.of("date",today().plusDays(1).toString(),"slot","LUNCH","first","清蒸鱼","second","冬瓜豆腐");
    }

    private long publishLunch(String admin) throws Exception {
        assertTrue(call(admin,"/meals/menu",lunch(),200).isMissingNode());
        var menus=call(admin,"/meals",null,200).get("menus");
        assertEquals(1,menus.size());
        return menus.get(0).get("id").asLong();
    }

    private Map<String,Object> mealOrder(long stay,long menu,String choice,String previous) {
        return Map.of("stayId",stay,"menuId",menu,"choice",choice,"previous",previous,"sample",false);
    }

    private long exampleLunch() {
        sql.update("""
            INSERT INTO meal_menu(site_id,meal_date,slot,first_dish,second_dish,published_by)
            VALUES(?,?,'LUNCH','示例面','示例粥',NULL)
            """,site,today().plusDays(1));
        return sql.queryForObject("SELECT id FROM meal_menu WHERE site_id=?",Long.class,site);
    }

    private Map<String,Object> replaceLunch(long menu) {
        var input=new HashMap<String,Object>(lunch());
        input.put("sampleId",menu);
        return input;
    }

    @Test void replaceOnlyOwnOpenSampleAndRejectStaleOrder() throws Exception {
        assertEquals(1,sql.update("UPDATE account SET site_id=? WHERE id=? AND site_id=?",site+1,site+9,site));
        long stay=checkIn(), menu=exampleLunch();
        var change=replaceLunch(menu);
        var visible=call("elder","/meals",null,200).path("menus").get(0);
        assertTrue(visible.get("sample").asBoolean());
        assertFalse(visible.has("firstCount"));
        assertFalse(visible.has("replaceable"));
        assertTrue(call("admin","/meals",null,200).path("menus").get(0).get("replaceable").asBoolean());
        var selection=new HashMap<>(mealOrder(stay,menu,"FIRST","NONE"));
        call("elder","/meals/order",selection,409);
        selection.put("sample",true);
        call("admin2","/meals/menu",change,404);
        call("care","/meals/menu",change,403);
        var wrongSlot=new HashMap<>(change);
        wrongSlot.put("slot","DINNER");
        call("admin","/meals/menu",wrongSlot,409);
        call("admin","/meals/menu",change,200);
        call("admin","/meals/menu",change,409);
        call("elder","/meals/order",selection,409);
        var published=call("elder","/meals",null,200).path("menus").get(0);
        assertFalse(published.get("sample").asBoolean());
        assertEquals("清蒸鱼",published.get("first").asText());
        call("elder","/meals/order",mealOrder(stay,menu,"FIRST","NONE"),200);
    }

    @Test void historicalOrderProtectsOriginalDishesEvenWhenPortionCountIsZero() throws Exception {
        long stay=checkIn(), menu=exampleLunch();
        var selection=new HashMap<>(mealOrder(stay,menu,"FIRST","NONE"));
        selection.put("sample",true);
        call("care","/meals/order",selection,200);
        call("admin","/meals/menu",replaceLunch(menu),409);
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        var summary=call("admin","/meals",null,200).path("menus").get(0);
        assertEquals(0,summary.get("firstCount").asInt());
        assertFalse(summary.get("replaceable").asBoolean());
        call("admin","/meals/menu",replaceLunch(menu),409);
        assertEquals("示例面",call("elder","/meals",null,200).path("menus").get(0).get("first").asText());
    }

    @Test void menuReplacementAndSelectionCannotBothSucceed() throws Exception {
        long stay=checkIn(), menu=exampleLunch();
        var order=new HashMap<>(mealOrder(stay,menu,"FIRST","NONE"));
        order.put("sample",true);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var barrier=new CyclicBarrier(2);
            var left=pool.submit(()->racePost("elder","/meals/order",order,barrier));
            var right=pool.submit(()->racePost("admin","/meals/menu",replaceLunch(menu),barrier));
            int selected=left.get(15,TimeUnit.SECONDS),replaced=right.get(15,TimeUnit.SECONDS);
            assertEquals(Set.of(200,409),new HashSet<>(List.of(selected,replaced)));
            var board=call("elder","/meals",null,200);
            assertEquals(selected==200?1:0,board.get("orders").size());
            assertEquals(selected==200?"示例面":"清蒸鱼",board.get("menus").get(0).get("first").asText());
        } finally { pool.shutdownNow(); }
    }

    @Test void menuPublicationRequiresLocalAdminAndDistinctDishesInSevenDayWindow() throws Exception {
        call(null,"/meals",null,401);
        call(null,"/meals/menu",lunch(),401);
        for (String user:List.of("desk","care","elder","family")) call(user,"/meals/menu",lunch(),403);
        for (String key:lunch().keySet()) {
            var bad=new HashMap<>(lunch());
            bad.remove(key);
            call("admin","/meals/menu",bad,400);
        }
        for (var invalid:List.of(Map.of("date",today().minusDays(1).toString()),
                Map.of("date",today().plusDays(7).toString()),Map.of("slot","SNACK"),
                Map.of("first"," "),Map.of("second","清蒸鱼"),
                Map.of("first","菜".repeat(81)),Map.of("second","菜".repeat(81)))) {
            var bad=new HashMap<>(lunch());
            bad.putAll(invalid);
            call("admin","/meals/menu",bad,400);
        }
        assertEquals(0,sql.queryForObject("SELECT COUNT(*) FROM meal_menu WHERE site_id=?",Integer.class,site));
        long menu=publishLunch("admin");
        var changed=new HashMap<>(lunch());
        changed.put("first","番茄鸡蛋");
        call("admin","/meals/menu",changed,409);
        var board=call("admin","/meals",null,200);
        assertEquals(today().toString(),board.get("today").asText());
        assertTrue(board.hasNonNull("now"));
        var published=board.get("menus").get(0);
        assertEquals(menu,published.get("id").asLong());
        lunch().forEach((key,value)->assertEquals(value,published.get(key).asText()));
        assertFalse(published.get("closed").asBoolean());
        changed.put("date",today().plusDays(6).toString());
        changed.put("slot","DINNER");
        changed.put("first","菜".repeat(80));
        call("admin","/meals/menu",changed,200);
        assertEquals(2,call("desk","/meals",null,200).get("menus").size());
    }

    @Test void onlyResidentAndAssignedCaregiverShareOrderWhileAdminSeesCountsOnly() throws Exception {
        long stay=checkIn(),menu=publishLunch("admin");
        call("desk",access(stay,site+6),grant("CARE"),200);
        var first=mealOrder(stay,menu,"FIRST","NONE");
        call(null,"/meals/order",first,401);
        assertTrue(call("elder","/meals/order",first,200).isMissingNode());
        for (String user:List.of("elder","care","care2","admin","desk","family")) {
            var board=call(user,"/meals",null,200);
            var item=board.get("menus").get(0);
            assertEquals(menu,item.get("id").asLong());
            if (user.equals("admin")) {
                assertEquals(1,item.get("firstCount").asInt());
                assertEquals(0,item.get("secondCount").asInt());
            } else {
                assertFalse(item.has("firstCount") || item.has("secondCount"));
            }
            var residents=board.get("residents");
            var orders=board.get("orders");
            if (user.equals("elder") || user.equals("care")) {
                assertEquals(1,residents.size());
                assertEquals(stay,residents.get(0).get("stayId").asLong());
                assertEquals("模拟甲",residents.get(0).get("name").asText());
                assertEquals("202-1",residents.get(0).get("bed").asText());
                assertEquals(1,orders.size());
                assertEquals(stay,orders.get(0).get("stayId").asLong());
                assertEquals(menu,orders.get(0).get("menuId").asLong());
                assertEquals("FIRST",orders.get(0).get("choice").asText());
            } else {
                assertTrue(residents.isArray() && residents.isEmpty());
                assertTrue(orders.isArray() && orders.isEmpty());
                call(user,"/meals/order",mealOrder(stay,menu,"CANCEL","FIRST"),403);
            }
        }
        call("care","/meals/order",mealOrder(stay,menu,"FIRST","FIRST"),409);
        call("care","/meals/order",mealOrder(stay,menu,"SECOND","FIRST"),200);
        call("elder","/meals/order",mealOrder(stay,menu,"CANCEL","FIRST"),409);
        var counts=call("admin","/meals",null,200).get("menus").get(0);
        assertEquals(0,counts.get("firstCount").asInt());
        assertEquals(1,counts.get("secondCount").asInt());
        call("elder","/meals/order",mealOrder(stay,menu,"CANCEL","SECOND"),200);
        call("care","/meals/order",mealOrder(stay,menu,"CANCEL","SECOND"),409);
        assertEquals(0,sql.queryForObject("SELECT COUNT(*) FROM meal_order WHERE site_id=?",Integer.class,site));
    }

    @Test void malformedOrExpiredMealOrdersLeaveNoSelection() throws Exception {
        long stay=checkIn(),menu=publishLunch("admin");
        var order=mealOrder(stay,menu,"FIRST","NONE");
        for (String key:order.keySet()) {
            var bad=new HashMap<>(order);
            bad.remove(key);
            call("elder","/meals/order",bad,400);
        }
        call("care","/meals/order",mealOrder(stay,menu,"THIRD","NONE"),400);
        call("elder","/meals/order",mealOrder(stay,menu,"FIRST","CANCEL"),400);
        sql.update("UPDATE meal_menu SET meal_date=? WHERE site_id=? AND id=?",today().minusDays(1),site,menu);
        assertTrue(call("elder","/meals",null,200).get("menus").isEmpty());
        call("elder","/meals/order",order,400);
        assertEquals(0,sql.queryForObject("SELECT COUNT(*) FROM meal_order WHERE site_id=?",Integer.class,site));
    }

    @Test void identicalMealsAtTwoSitesNeverShareOrdersOrCounts() throws Exception {
        sql.update("UPDATE account SET site_id=? WHERE id=? AND site_id=?",site+1,site+9,site);
        sql.update("UPDATE account SET role='care' WHERE id=? AND site_id=?",site+8,site+1);
        long stay=checkIn(),local=publishLunch("admin"),remote=publishLunch("admin2");
        assertNotEquals(local,remote);
        call("elder","/meals/order",mealOrder(stay,remote,"FIRST","NONE"),404);
        call("north","/meals/order",mealOrder(stay,remote,"FIRST","NONE"),404);
        call("care","/meals/order",mealOrder(stay,local,"SECOND","NONE"),200);
        assertEquals(1,call("admin","/meals",null,200).get("menus").get(0).get("secondCount").asInt());
        var otherMenu=call("admin2","/meals",null,200).get("menus").get(0);
        assertEquals(0,otherMenu.get("firstCount").asInt()+otherMenu.get("secondCount").asInt());
        assertTrue(call("north","/meals",null,200).get("residents").isEmpty());
    }

    @Test void mealAccessFollowsAssignmentAndNeverCarriesAcrossReadmission() throws Exception {
        long stay=checkIn(),menu=publishLunch("admin");
        call("care","/meals/order",mealOrder(stay,menu,"FIRST","NONE"),200);
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",site+7),200);
        assertTrue(call("care","/meals",null,200).get("orders").isEmpty());
        var change=mealOrder(stay,menu,"SECOND","FIRST");
        call("care","/meals/order",change,403);
        call("care2","/meals/order",change,200);
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        call("elder","/meals/order",mealOrder(stay,menu,"CANCEL","SECOND"),409);
        assertTrue(call("care2","/meals",null,200).get("residents").isEmpty());
        assertEquals(0,call("admin","/meals",null,200).get("menus").get(0).get("secondCount").asInt());
        long current=checkIn();
        var board=call("elder","/meals",null,200);
        assertEquals(current,board.get("residents").get(0).get("stayId").asLong());
        assertTrue(board.get("orders").isEmpty());
        call("elder","/meals/order",mealOrder(current,menu,"FIRST","NONE"),200);
        assertEquals("SECOND",sql.queryForObject("SELECT choice FROM meal_order WHERE site_id=? AND stay_id=? AND menu_id=?",
                String.class,site,stay,menu));
    }

    private int racePost(String user,String path,Map<String,Object> input,CyclicBarrier barrier) throws Exception {
        var request=post("/api"+path).header("X-Xianghe","1").contentType("application/json")
                .content(json.writeValueAsBytes(input)).session(login(user));
        barrier.await(10,TimeUnit.SECONDS);
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    @Test void competingResidentAndCaregiverCannotOverwriteEachOthersMeal() throws Exception {
        long stay=checkIn(),menu=publishLunch("admin");
        var pool=Executors.newFixedThreadPool(2);
        try {
            var barrier=new CyclicBarrier(2);
            var resident=pool.submit(()->racePost("elder","/meals/order",mealOrder(stay,menu,"FIRST","NONE"),barrier));
            var helper=pool.submit(()->racePost("care","/meals/order",mealOrder(stay,menu,"SECOND","NONE"),barrier));
            int left=resident.get(15,TimeUnit.SECONDS),right=helper.get(15,TimeUnit.SECONDS);
            assertEquals(Set.of(200,409),new HashSet<>(List.of(left,right)));
            var result=sql.queryForMap("SELECT choice,updated_by FROM meal_order WHERE site_id=? AND stay_id=? AND menu_id=?",
                    site,stay,menu);
            assertEquals(left==200?"FIRST":"SECOND",result.get("choice"));
            assertEquals(left==200?site+5:nurse,((Number)result.get("updated_by")).longValue());
        } finally { pool.shutdownNow(); }
    }

    private Map<String,Object> planOrder(long stay, String code, String action, long previous) {
        return Map.of("stayId",stay,"code",code,"action",action,"previousId",previous,
                "requestId",UUID.randomUUID().toString());
    }

    private JsonNode ownPeriods() throws Exception {
        return call("elder","/care-plans",null,200).get("residents").get(0).get("periods");
    }

    @Test void carePlanConfirmationPersistsPriceOnceAndRenewalStartsAfterCurrentPeriod() throws Exception {
        long stay=checkIn();
        var board=call("elder","/care-plans",null,200);
        var firstDay=LocalDate.parse(board.get("today").asText());
        assertEquals(3,board.get("plans").size());
        assertTrue(board.get("residents").get(0).get("periods").isEmpty());
        var order=planOrder(stay,"DAILY","START",0);
        assertTrue(call("elder","/care-plans",order,200).isMissingNode());
        call("elder","/care-plans",order,200);
        var current=ownPeriods().get(0);
        long id=current.get("id").asLong();
        assertEquals("起居关怀",current.get("name").asText());
        assertEquals(19800,current.get("priceFen").asInt());
        assertEquals(firstDay.toString(),current.get("startOn").asText());
        assertEquals(firstDay.plusDays(29).toString(),current.get("endOn").asText());
        assertFalse(current.has("requestId"));

        var altered=new HashMap<>(order);
        altered.put("code","COMPANY");
        call("elder","/care-plans",altered,409);
        call("elder","/care-plans",planOrder(stay,"DAILY","START",0),409);
        call("elder","/care-plans",planOrder(stay,"COMPANY","RENEW",id),409);
        call("elder","/care-plans",planOrder(stay,"DAILY","SWITCH",id),409);
        var renew=planOrder(stay,"DAILY","RENEW",id);
        call("elder","/care-plans",renew,200);
        call("elder","/care-plans",renew,200);
        call("elder","/care-plans",order,200);
        var periods=ownPeriods();
        assertEquals(2,periods.size());
        assertEquals(current,periods.get(1));
        var next=periods.get(0);
        assertEquals("RENEW",next.get("action").asText());
        assertEquals(firstDay.plusDays(30).toString(),next.get("startOn").asText());
        assertEquals(firstDay.plusDays(59).toString(),next.get("endOn").asText());
        call("elder","/care-plans",planOrder(stay,"COMFORT","SWITCH",next.get("id").asLong()),409);
        assertEquals(2,sql.queryForObject("SELECT COUNT(*) FROM audit WHERE site_id=? AND action LIKE '%护理套餐'",Integer.class,site));
        assertEquals(2,ownPeriods().size());
    }

    @Test void carePlanSwitchKeepsLastDayAndExpiredPlanRestartsFromToday() throws Exception {
        long stay=checkIn();
        call("elder","/care-plans",planOrder(stay,"COMPANY","START",0),200);
        long first=ownPeriods().get(0).get("id").asLong();
        sql.update("UPDATE care_plan_period SET start_on=CURRENT_DATE-INTERVAL 29 DAY,end_on=CURRENT_DATE WHERE site_id=? AND id=?",site,first);
        call("elder","/care-plans",planOrder(stay,"COMFORT","START",first),409);
        call("elder","/care-plans",planOrder(stay,"COMFORT","SWITCH",first),200);
        var periods=ownPeriods();
        var next=periods.get(0);
        assertEquals(49800,next.get("priceFen").asInt());
        assertEquals("SWITCH",next.get("action").asText());
        assertEquals(today().plusDays(1).toString(),next.get("startOn").asText());
        assertEquals("COMPANY",periods.get(1).get("code").asText());
        assertEquals(today().toString(),periods.get(1).get("endOn").asText());
        sql.update("UPDATE care_plan_period SET start_on=start_on-INTERVAL 35 DAY,end_on=end_on-INTERVAL 35 DAY WHERE site_id=?",site);
        long last=next.get("id").asLong();
        call("elder","/care-plans",planOrder(stay,"COMFORT","RENEW",last),409);
        call("elder","/care-plans",planOrder(stay,"COMFORT","START",last),200);
        assertEquals(today().toString(),ownPeriods().get(0).get("startOn").asText());
    }

    @Test void carePlansRejectMissingFieldsUnknownPlansAndClientPricesOrDates() throws Exception {
        long stay=checkIn();
        var order=planOrder(stay,"DAILY","START",0);
        for (String field:order.keySet()) {
            var missing=new HashMap<>(order);
            missing.remove(field);
            call("elder","/care-plans",missing,400);
        }
        for (var change:Map.<String,Object>of("code","X".repeat(25),"action","CANCEL","requestId","bad",
                "previousId",-1,"stayId",0,"priceFen",1,"startOn",today().minusDays(1).toString()).entrySet()) {
            var bad=new HashMap<>(order);
            bad.put(change.getKey(),change.getValue());
            call("elder","/care-plans",bad,400);
        }
        call("elder","/care-plans",planOrder(stay,"OTHER","START",0),400);
        var confirmed=new HashMap<>(order);
        confirmed.put("expectedToday",today().minusDays(1).toString());
        call("elder","/care-plans",confirmed,409);
        assertTrue(ownPeriods().isEmpty());
        confirmed.put("expectedToday",today().toString());
        call("elder","/care-plans",confirmed,200);
    }

    @Test void carePlanPermissionsRespectSitePersonAndCurrentAssignment() throws Exception {
        long stay=checkIn(),sameName=call("desk","/stays",form(other,"SIM-B"),200).asLong();
        var order=planOrder(stay,"DAILY","START",0);
        call(null,"/care-plans",null,401);
        call(null,"/care-plans",order,401);
        for (String user:List.of("desk","family")) call(user,"/care-plans",null,403);
        for (String user:List.of("care","admin","desk","family")) call(user,"/care-plans",order,403);
        call("elder","/care-plans",planOrder(sameName,"DAILY","START",0),403);
        assertTrue(ownPeriods().isEmpty());
        call("elder","/care-plans",order,200);
        assertEquals(1,call("elder","/care-plans",null,200).get("residents").size());
        var admin=call("admin","/care-plans",null,200).get("residents");
        assertEquals(2,admin.size());
        assertEquals(19800,admin.get(0).get("periods").get(0).get("priceFen").asInt());
        assertTrue(admin.get(1).get("periods").isEmpty());
        assertTrue(call("care2","/care-plans",null,200).get("residents").isEmpty());
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",site+7),200);
        assertEquals(sameName,call("care","/care-plans",null,200).get("residents").get(0).get("stayId").asLong());
        var assigned=call("care2","/care-plans",null,200).get("residents").get(0).get("periods").get(0);
        assertEquals("DAILY",assigned.get("code").asText());
        assertFalse(assigned.has("priceFen"));

        sql.update("UPDATE account SET site_id=? WHERE id=? AND site_id=?",site+1,site+9,site);
        assertTrue(call("admin2","/care-plans",null,200).get("residents").isEmpty());
        sql.update("INSERT INTO person(site_id,name,age,gender,level,document_no) VALUES(?,'模拟甲',77,'女','自理','SIM-A')",site+1);
        sql.update("""
            UPDATE account a JOIN person p ON p.site_id=a.site_id AND p.document_no='SIM-A'
            SET a.role='elder',a.person_id=p.id WHERE a.site_id=? AND a.id=?
            """,site+1,site+8);
        call("north","/care-plans",order,404);
    }

    @Test void carePlansEndAtCheckoutAndNeverCarryAcrossReadmission() throws Exception {
        long stay=checkIn();
        var order=planOrder(stay,"DAILY","START",0);
        call("elder","/care-plans",order,200);
        long latest=ownPeriods().get(0).get("id").asLong();
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        assertTrue(call("elder","/care-plans",null,200).get("residents").isEmpty());
        call("elder","/care-plans",order,409);
        call("elder","/care-plans",planOrder(stay,"DAILY","RENEW",latest),409);
        long current=checkIn();
        assertTrue(ownPeriods().isEmpty());
        var replay=new HashMap<>(order);
        replay.put("stayId",current);
        call("elder","/care-plans",replay,409);
        call("elder","/care-plans",planOrder(current,"DAILY","START",0),200);
        assertEquals(1,ownPeriods().size());
        assertEquals(2,sql.queryForObject("SELECT COUNT(*) FROM care_plan_period WHERE site_id=?",Integer.class,site));
    }

    @Test void concurrentCarePlanConfirmationAddsOnlyOnePeriodPerStep() throws Exception {
        long stay=checkIn();
        var pool=Executors.newFixedThreadPool(2);
        try {
            var order=planOrder(stay,"DAILY","START",0);
            var start=new CyclicBarrier(2);
            var first=pool.submit(()->racePost("elder","/care-plans",order,start));
            var duplicate=pool.submit(()->racePost("elder","/care-plans",order,start));
            assertEquals(200,first.get(15,TimeUnit.SECONDS));
            assertEquals(200,duplicate.get(15,TimeUnit.SECONDS));
            assertEquals(1,ownPeriods().size());
            long id=ownPeriods().get(0).get("id").asLong();
            var confirm=new CyclicBarrier(2);
            var renew=pool.submit(()->racePost("elder","/care-plans",planOrder(stay,"DAILY","RENEW",id),confirm));
            var change=pool.submit(()->racePost("elder","/care-plans",planOrder(stay,"COMPANY","SWITCH",id),confirm));
            assertEquals(Set.of(200,409),new HashSet<>(List.of(renew.get(15,TimeUnit.SECONDS),change.get(15,TimeUnit.SECONDS))));
            assertEquals(2,ownPeriods().size());
            assertEquals(2,sql.queryForObject("SELECT COUNT(*) FROM audit WHERE site_id=? AND action LIKE '%护理套餐'",Integer.class,site));
        } finally { pool.shutdownNow(); }
    }

    private Map<String,Object> outing(long stay) {
        var planned=today().plusDays(1).atTime(9,30);
        return Map.of("stayId",stay,"plannedAt",planned.toString(),"expectedAt",planned.plusHours(2).toString(),
                "reason","公园散步","companion","独自");
    }

    private JsonNode latestOuting(String user) throws Exception {
        return call(user,"/outings",null,200).get("outings").get(0);
    }

    private String outingAction(long id) { return "/outings/"+id+"/action"; }

    @Test void approvalIsNotDepartureAndEvenLateReturnKeepsTheBed() throws Exception {
        long stay=checkIn();
        assertTrue(call("elder","/outings",outing(stay),200).isMissingNode());
        var pending=latestOuting("desk");
        long id=pending.get("id").asLong();
        String path=outingAction(id);
        assertEquals("PENDING",pending.get("state").asText());
        assertEquals("模拟甲",pending.get("name").asText());
        assertEquals("202-1",pending.get("bed").asText());
        assertEquals("独自",pending.get("companion").asText());
        assertFalse(pending.has("leftAt") || pending.has("returnedAt") || pending.has("note"));
        call("desk",path,Map.of("action","LEAVE"),409);
        call("desk",path,Map.of("action","APPROVE"),403);
        assertTrue(call("admin",path,Map.of("action","APPROVE"),200).isMissingNode());
        var approved=latestOuting("care");
        assertEquals("APPROVED",approved.get("state").asText());
        assertFalse(call("desk","/beds",null,200).get(0).get("away").asBoolean());
        assertFalse(approved.has("leftAt"));
        call("admin",path,Map.of("action","APPROVE"),409);
        call("care","/outings",outing(stay),409);
        call("admin",path,Map.of("action","LEAVE"),403);
        call("desk",path,Map.of("action","RETURN"),409);
        call("desk",path,Map.of("action","LEAVE"),200);
        var away=latestOuting("elder");
        assertEquals("AWAY",away.get("state").asText());
        assertTrue(call("desk","/beds",null,200).get(0).get("away").asBoolean());
        assertTrue(away.hasNonNull("leftAt"));
        assertFalse(away.has("returnedAt"));
        assertEquals(stay,call("desk","/beds",null,200).get(0).get("stayId").asLong());
        call("desk","/stays",form(bed,"SIM-B"),409);
        call("elder",path,Map.of("action","CANCEL"),409);
        call("desk",path,Map.of("action","LEAVE"),409);
        call("desk","/outings",outing(stay),409);
        // 只移动本用例的虚构时间，模拟超出预计返院时间后实际返回。
        sql.update("""
            UPDATE outing SET planned_at=NOW()-INTERVAL 3 HOUR,expected_at=NOW()-INTERVAL 1 HOUR,
                   left_at=NOW()-INTERVAL 2 HOUR WHERE site_id=? AND id=?
            """,site,id);
        call("care",path,Map.of("action","RETURN"),403);
        call("desk",path,Map.of("action","RETURN"),200);
        call("desk",path,Map.of("action","RETURN"),409);
        var returned=latestOuting("admin");
        assertEquals("RETURNED",returned.get("state").asText());
        assertFalse(call("desk","/beds",null,200).get(0).get("away").asBoolean());
        assertTrue(LocalDateTime.parse(returned.get("returnedAt").asText())
                .isAfter(LocalDateTime.parse(returned.get("expectedAt").asText())));
        assertEquals(1,sql.queryForObject("""
            SELECT COUNT(*) FROM outing WHERE site_id=? AND id=? AND requested_by=? AND reviewed_by=?
              AND left_by=? AND returned_by=? AND open_stay IS NULL
            """,Integer.class,site,id,site+5,site+4,site+1,site+1));
        call("care","/outings",outing(stay),200);
        assertEquals(2,call("elder","/outings",null,200).get("outings").size());
    }

    @Test void outingFieldsAndRejectionReasonAreValidatedBeforeSaving() throws Exception {
        long stay=checkIn();
        var input=outing(stay);
        for (String key:input.keySet()) {
            var bad=new HashMap<>(input);
            bad.remove(key);
            call("desk","/outings",bad,400);
        }
        for (var invalid:List.of(Map.of("reason"," "),Map.of("companion"," "),
                Map.of("reason","长".repeat(121)),Map.of("companion","人".repeat(41)),
                Map.of("plannedAt",today().minusDays(1).atStartOfDay().toString()),
                Map.of("expectedAt",input.get("plannedAt")),Map.of("state","APPROVED"))) {
            var bad=new HashMap<>(input);
            bad.putAll(invalid);
            call("desk","/outings",bad,400);
        }
        assertTrue(call("desk","/outings",null,200).get("outings").isEmpty());
        call("desk","/outings",input,200);
        String path=outingAction(latestOuting("admin").get("id").asLong());
        call("admin",path,Map.of("action","UNKNOWN"),400);
        call("admin",path,Map.of("action","REJECT"),400);
        call("admin",path,Map.of("action","REJECT","note","  "),400);
        call("admin",path,Map.of("action","REJECT","note","字".repeat(201)),400);
        assertEquals("PENDING",latestOuting("elder").get("state").asText());
        call("admin",path,Map.of("action","REJECT","note"," 请补充接送安排 "),200);
        var rejected=latestOuting("elder");
        assertEquals("REJECTED",rejected.get("state").asText());
        assertEquals("请补充接送安排",rejected.get("note").asText());
        call("admin",path,Map.of("action","APPROVE"),409);
        call("elder","/outings",input,200);
    }

    @Test void outingPermissionsRespectSiteIdentityAndCurrentNurse() throws Exception {
        long stay=checkIn();
        call("desk",access(stay,site+6),grant("CARE"),200);
        call(null,"/outings",null,401);
        call("family","/outings",null,403);
        for (String user:List.of("family","care2","admin")) call(user,"/outings",outing(stay),403);
        call("north","/outings",outing(stay),404);
        var another=form(other,"SIM-B");
        another.put("nurseId",site+7);
        long second=call("desk","/stays",another,200).asLong();
        call("elder","/outings",outing(second),403);
        call("care","/outings",outing(stay),200);
        String path=outingAction(latestOuting("elder").get("id").asLong());
        call("north",path,Map.of("action","CANCEL"),404);
        call("family",path,Map.of("action","CANCEL"),403);
        call("admin",path,Map.of("action","CANCEL"),403);
        call("care2",path,Map.of("action","CANCEL"),403);
        var board=call("elder","/outings",null,200);
        assertTrue(board.hasNonNull("now"));
        assertEquals(1,board.get("residents").size());
        assertEquals(stay,board.get("residents").get(0).get("stayId").asLong());
        assertEquals(2,call("admin","/outings",null,200).get("residents").size());
        assertTrue(call("north","/outings",null,200).get("outings").isEmpty());
        assertTrue(call("care2","/outings",null,200).get("outings").isEmpty());
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",site+7),200);
        assertTrue(call("care","/outings",null,200).get("outings").isEmpty());
        call("care",path,Map.of("action","CANCEL"),403);
        call("care2",path,Map.of("action","CANCEL"),200);
        assertEquals("CANCELLED",latestOuting("elder").get("state").asText());
    }

    @Test void expiredRequestMayBeRejectedButCannotBeApprovedFromAStalePage() throws Exception {
        long stay=checkIn();
        call("elder","/outings",outing(stay),200);
        long id=latestOuting("admin").get("id").asLong();
        sql.update("""
            UPDATE outing SET planned_at=NOW()-INTERVAL 2 HOUR,expected_at=NOW()-INTERVAL 1 HOUR
            WHERE site_id=? AND id=?
            """,site,id);
        call("admin",outingAction(id),Map.of("action","APPROVE"),409);
        assertEquals("PENDING",latestOuting("elder").get("state").asText());
        call("admin",outingAction(id),Map.of("action","REJECT","note","预计返院时间已过，请重新申请"),200);
        assertEquals("REJECTED",latestOuting("desk").get("state").asText());
    }

    @Test void expiredApprovalCannotStartAndHistoryDoesNotPassToNewStay() throws Exception {
        long stay=checkIn();
        call("elder","/outings",outing(stay),200);
        long id=latestOuting("desk").get("id").asLong();
        String path=outingAction(id);
        call("admin",path,Map.of("action","APPROVE"),200);
        sql.update("""
            UPDATE outing SET planned_at=NOW()-INTERVAL 2 HOUR,expected_at=NOW()-INTERVAL 1 HOUR
            WHERE site_id=? AND id=?
            """,site,id);
        call("desk",path,Map.of("action","LEAVE"),409);
        assertFalse(latestOuting("elder").has("leftAt"));
        call("elder",path,Map.of("action","CANCEL"),200);
        call("desk","/outings",outing(stay),200);
        long pending=latestOuting("desk").get("id").asLong();
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        call("admin",outingAction(pending),Map.of("action","APPROVE"),409);
        call("desk","/outings",outing(stay),409);
        assertTrue(call("admin","/outings",null,200).get("outings").isEmpty());
        long current=checkIn();
        assertTrue(call("elder","/outings",null,200).get("outings").isEmpty());
        call("elder","/outings",outing(current),200);
        assertEquals(current,latestOuting("elder").get("stayId").asLong());
        assertEquals(2,sql.queryForObject("SELECT COUNT(*) FROM outing WHERE site_id=? AND stay_id=?",Integer.class,site,stay));
    }

    @Test void simultaneousOutingRequestsCreateOnlyOneOpenApplication() throws Exception {
        long stay=checkIn();
        var pool=Executors.newFixedThreadPool(2);
        try {
            var barrier=new CyclicBarrier(2);
            var resident=pool.submit(()->racePost("elder","/outings",outing(stay),barrier));
            var nurse=pool.submit(()->racePost("care","/outings",outing(stay),barrier));
            assertEquals(Set.of(200,409),new HashSet<>(List.of(resident.get(15,TimeUnit.SECONDS),nurse.get(15,TimeUnit.SECONDS))));
            assertEquals(1,sql.queryForObject("SELECT COUNT(*) FROM outing WHERE site_id=? AND open_stay=?",Integer.class,site,stay));
            assertEquals(1,sql.queryForObject("SELECT COUNT(*) FROM audit WHERE site_id=? AND action='申请外出'",Integer.class,site));
        } finally { pool.shutdownNow(); }
    }
}
