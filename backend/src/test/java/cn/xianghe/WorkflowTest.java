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
    "spring.datasource.url=jdbc:mysql://127.0.0.1:${DB_PORT:3306}/xianghe_test?connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true",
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
                    login.equals("elder")||login.equals("family")?person:null,login.equals("admin"));
        }
        for(int offset=0;offset<=1;offset++) {
            sql.update("INSERT INTO room(id,site_id,floor,room_no) VALUES(?,?,2,'202')",room+offset,site+offset);
            sql.update("INSERT INTO bed(id,site_id,room_id,position_no) VALUES(?,?,?,1)",bed+10*offset,site+offset,room+offset);
        }
        sql.update("INSERT INTO bed(id,site_id,room_id,position_no) VALUES(?,?,?,2)",other,site,room);
    }

    @AfterEach void removeOwnFixtures() {
        if (!ownsSites) return;
        for (String table : List.of("audit","care_change","care_record","stay_difference","stay","bed","room","account","person")) {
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
        return Map.of("stayId",stay,"kind","散步","summary","庭院小坐","internalNote","仅供交班",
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

    @Test void careCorrectionAuthorizationRevocationAndReassignment() throws Exception {
        long stay=checkIn();
        call("care2","/records",entry(stay),403);
        long id=call("care","/records",entry(stay),200).asLong();
        call("family","/records",null,403);
        assertTrue(call("family","/home",null,200).get("stay").isNull());
        call("desk","/stays/"+stay+"/share",Map.of("enabled",true),200);
        var shared=call("family","/home",null,200);
        assertEquals(1,shared.get("records").size());
        assertFalse(shared.toString().contains("internalNote"));
        assertFalse(shared.toString().contains("仅供交班"));
        call("elder","/records/"+id+"/request",Map.of(),200);
        var change=new HashMap<>(entry(stay));
        change.remove("stayId");
        change.put("summary","庭院散步");
        change.put("revision",0);
        change.put("reason","长者核对");
        call("care","/records/"+id+"/correct",change,200);
        call("care","/records/"+id+"/correct",change,409);
        var versions=call("admin","/records/"+id+"/history",null,200);
        assertEquals("庭院小坐",versions.get(0).get("summary").asText());
        assertEquals("庭院散步",call("family","/home",null,200).path("records").get(0).path("summary").asText());
        call("elder","/home/revoke",Map.of(),200);
        assertEquals(0,call("family","/home",null,200).get("records").size());
        call("admin","/staff/"+nurse+"/status",Map.of("active",false),409);
        call("admin","/stays/"+stay+"/assign",Map.of("nurseId",site+7),200);
        call("care","/records/"+id+"/history",null,403);
        call("admin","/staff/"+nurse+"/status",Map.of("active",false),200);
        call("care","/stays",null,401);
    }

    @Test void onlyAdministratorReviewsAnOutstandingRequestAfterHandover() throws Exception {
        long stay=checkIn();
        long id=call("care","/records",entry(stay),200).asLong();
        String url="/records/"+id+"/correct";
        var change=new HashMap<>(entry(stay));
        change.remove("stayId");
        change.put("summary","在庭院散步五分钟后休息");
        change.put("revision",0);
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
        call("desk","/stays/"+first+"/share",Map.of("enabled",true),200);
        call("care","/records",entry(first),200);
        call("desk","/stays/"+first+"/discharge",Map.of("settled",false),400);
        assertEquals(1,call("family","/home",null,200).get("records").size());
        call("desk","/stays/"+first+"/discharge",checkout(),200);
        assertTrue(call("family","/home",null,200).get("stay").isNull());
        var second=checkIn();
        assertNotEquals(first,second);
        assertTrue(call("family","/home",null,200).get("stay").isNull());
        call("desk","/stays/"+second+"/share",Map.of("enabled",true),200);
        assertTrue(call("family","/home",null,200).get("records").isEmpty());
        var all=call("admin","/stays",null,200);
        assertEquals(2,all.size());
        assertEquals(1,call("admin","/records",null,200).size());
        var log=call("admin","/audit",null,200);
        assertTrue(log.toString().contains("办理退住"));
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
        call("family","/home/revoke",Map.of(),403);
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
        correction.put("kind","陪同散步");
        correction.put("reason","核查交班本，更新项目");
        correction.put("revision",0);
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

    @Test void inactiveAuthorAfterDischargeStillAllowsSupervisorReview() throws Exception {
        long stay=checkIn();
        long id=call("care","/records",entry(stay),200).asLong();
        call("desk","/stays/"+stay+"/discharge",checkout(),200);
        call("admin","/staff/"+nurse+"/status",Map.of("active",false),200);
        call("admin","/records/"+id+"/report",Map.of("reason","长者对服务时间有疑问"),200);
        var edit=new HashMap<>(entry(stay));
        edit.remove("stayId");
        edit.put("reason","核实后维持原时间");
        edit.put("revision",0);
        var otherDay=new HashMap<>(edit);
        otherDay.put("happenedAt",today().plusDays(1)+"T00:00:00");
        call("admin","/records/"+id+"/correct",otherDay,400);
        call("admin","/records/"+id+"/correct",edit,200);
        assertEquals(1,call("admin","/records/"+id+"/history",null,200).size());
    }
}
