package com.addressbook;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.util.*;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers={Addresses.class,Accounts.class}, properties="ADMIN_PASSWORD=only-test-password")
@Import(Security.class)
@AutoConfigureMockMvc(printOnlyOnFailure=false, print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RestEndpointsTest {
    static final String ADDRESSES="/api/addresses", USERS="/api/users", AUTH="/api/auth/";
    static final String PASSWORD="only-test-password";
    static final String ADDRESS="""
        {"name":"Alex Example","zip":"SW1A 1AA","city":"London","street":"2 Example Square","kind":"Permanent"}
        """;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    String admin, user, viewer;

    MockHttpServletResponse login(String name) throws Exception {
        return mvc.perform(post(AUTH+"login").header("X-Client","addressbook").contentType("application/json")
                .content(json.writeValueAsString(Map.of("username",name,"password",PASSWORD))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.username").value(name))
            .andExpect(jsonPath("$.token").isNotEmpty()).andExpect(cookie().httpOnly("refresh",true))
            .andReturn().getResponse();
    }

    String bearer(MockHttpServletResponse response) throws Exception {
        return "Bearer "+json.readTree(response.getContentAsByteArray()).get("token").asText();
    }

    String account(String name,String role,boolean enabled) throws Exception {
        return json.writeValueAsString(Map.of("username",name,"role",role,"enabled",enabled,"password",PASSWORD));
    }

    String create(String name,String role) throws Exception {
        mvc.perform(post(USERS).header("Authorization",admin).contentType("application/json")
            .content(account(name,role,true))).andExpect(status().isOk());
        return bearer(login(name));
    }

    @MockitoBean AddressRepository addresses;
    @MockitoBean(reset=org.springframework.test.context.bean.override.mockito.MockReset.NONE) AccountRepository accounts;
    @MockitoBean(reset=org.springframework.test.context.bean.override.mockito.MockReset.NONE) SessionRepository sessions;

    @Test void allRepositoriesAreMocks() {
        assertTrue(mockingDetails(addresses).isMock());
        assertTrue(mockingDetails(accounts).isMock());
        assertTrue(mockingDetails(sessions).isMock());
    }

    private Account accountFixture(String name, String hash, String role, boolean enabled) {
        Account a=new Account();
        a.username=name;
        a.hash=hash;
        a.role=role;
        a.enabled=enabled;
        return a;
    }

    @BeforeAll void setup() throws Exception {
        Map<String,Account> users=new HashMap<>();
        Map<String,LoginSession> active=new HashMap<>();
        users.put("admin",accountFixture("admin",new BCryptPasswordEncoder(4).encode(PASSWORD),"ADMIN",true));
        when(accounts.findByUsername(anyString())).thenAnswer(i->Optional.ofNullable(users.get(i.getArgument(0))));
        when(accounts.findByUsernameAndEnabledTrue(anyString())).thenAnswer(i->
            Optional.ofNullable(users.get(i.getArgument(0))).filter(a->a.enabled));
        when(accounts.findAllByOrderByUsernameAsc()).thenAnswer(i->List.copyOf(users.values()));
        when(accounts.insertUnique(anyString(),anyString(),anyString(),anyBoolean())).thenAnswer(i->{
            Account a=accountFixture(i.getArgument(0),i.getArgument(1),i.getArgument(2),i.getArgument(3));
            return users.putIfAbsent(a.username,a)==null?1:0;
        });
        when(sessions.save(any(LoginSession.class))).thenAnswer(i->{
            LoginSession session=i.getArgument(0);
            active.put(session.digest,session);
            return session;
        });
        when(sessions.findByDigest(anyString())).thenAnswer(i->Optional.ofNullable(active.get(i.getArgument(0))));
        when(sessions.consume(anyString())).thenAnswer(i->active.remove(i.getArgument(0))==null?0:1);
        doAnswer(i->{active.values().removeIf(s->s.account==i.getArgument(0));return null;})
            .when(sessions).revoke(any());
        when(sessions.existsBySidAndAccountUsernameAndAccountRoleAndAccountEnabledTrueAndExpiresAfter(
            any(),anyString(),anyString(),any())).thenAnswer(i->active.values().stream().anyMatch(s->
                s.sid.equals(i.getArgument(0)) && s.account.username.equals(i.getArgument(1))
                && s.account.role.equals(i.getArgument(2)) && s.account.enabled && s.expires.isAfter(i.getArgument(3))));

        admin=bearer(login("admin"));
        user=create("editor","USER");
        viewer=create("reader","VIEWER");
    }


    @ParameterizedTest
    @ValueSource(strings={"02108","SW1A 1AA","K1A 0B1","12345-6789"})
    void acceptsPostalCodes(String postalCode) throws Exception {
        when(addresses.save(any(AddressEntity.class))).thenAnswer(i->{
            AddressEntity entity=i.getArgument(0);
            entity.id=42L;
            return entity;
        });
        mvc.perform(post(ADDRESSES).header("Authorization",user).contentType("application/json")
            .content(ADDRESS.replace("SW1A 1AA",postalCode)))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.zip").value(postalCode));
    }

    @Test void addressLifecycle() throws Exception {
        when(addresses.save(any(AddressEntity.class))).thenAnswer(i->{
            AddressEntity entity=i.getArgument(0);
            entity.id=42L;
            return entity;
        });
        var result=mvc.perform(post(ADDRESSES).header("Authorization",user)
            .contentType("application/json").content(ADDRESS))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.name").value("Alex Example")).andReturn().getResponse();
        String path=ADDRESSES+"/"+json.readTree(result.getContentAsByteArray()).get("id");
        assertEquals(path,result.getHeader("Location"));
        var saved=org.mockito.ArgumentCaptor.forClass(AddressEntity.class);
        verify(addresses).save(saved.capture());
        var entity=saved.getValue();
        when(addresses.findById(42L)).thenReturn(Optional.of(entity));
        when(addresses.search("LONDON")).thenReturn(List.of(entity));
        mvc.perform(get(ADDRESSES).param("q","LONDON").header("Authorization",viewer))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].zip").value("SW1A 1AA"));
        mvc.perform(get(ADDRESSES).param("q","%").header("Authorization",viewer))
            .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(put(path).header("Authorization",user).contentType("application/json")
            .content(ADDRESS.replace("Permanent","Temporary"))).andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization",viewer)).andExpect(status().isOk())
            .andExpect(jsonPath("$.kind").value("Temporary"));
        mvc.perform(delete(path).header("Authorization",admin)).andExpect(status().isNoContent());
        verify(addresses).delete(entity);
        when(addresses.findById(42L)).thenReturn(Optional.empty());
        mvc.perform(get(path).header("Authorization",admin)).andExpect(status().isNotFound());
        mvc.perform(put(path).header("Authorization",admin).contentType("application/json")
            .content(ADDRESS)).andExpect(status().isNotFound());
        mvc.perform(delete(path).header("Authorization",admin)).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings={"SW1A 1AA","Alex Example","London","2 Example Square","Permanent"})
    void invalidAddress(String field) throws Exception {
        String body=ADDRESS.replace(field,field.equals("SW1A 1AA")?"!!!":" ");
        mvc.perform(post(ADDRESSES).header("Authorization",user).contentType("application/json")
            .content(body)).andExpect(status().isBadRequest());
        mvc.perform(put(ADDRESSES+"/1").header("Authorization",user).contentType("application/json")
            .content(body)).andExpect(status().isBadRequest());
    }

    @Test void rolesAreEnforced() throws Exception {
        mvc.perform(get(ADDRESSES)).andExpect(status().isUnauthorized());
        mvc.perform(get(USERS)).andExpect(status().isUnauthorized());
        mvc.perform(post(ADDRESSES).header("Authorization",viewer).contentType("application/json")
            .content(ADDRESS)).andExpect(status().isForbidden());
        mvc.perform(put(ADDRESSES+"/1").header("Authorization",viewer).contentType("application/json")
            .content(ADDRESS)).andExpect(status().isForbidden());
        for(String token:new String[]{viewer,user}) {
            mvc.perform(delete(ADDRESSES+"/1").header("Authorization",token)).andExpect(status().isForbidden());
            mvc.perform(get(USERS).header("Authorization",token)).andExpect(status().isForbidden());
            mvc.perform(post(USERS).header("Authorization",token)).andExpect(status().isForbidden());
            mvc.perform(put(USERS+"/admin").header("Authorization",token)).andExpect(status().isForbidden());
        }
    }

    @Test void disableRevokesAccess() throws Exception {
        String token=create("temporary","USER");
        mvc.perform(get(USERS).header("Authorization",admin)).andExpect(status().isOk())
            .andExpect(jsonPath("$[*].hash").doesNotExist()).andExpect(jsonPath("$[*].password").doesNotExist());
        mvc.perform(post(USERS).header("Authorization",admin).contentType("application/json")
            .content(account("temporary","ADMIN",true))).andExpect(status().isConflict());
        mvc.perform(put(USERS+"/temporary").header("Authorization",admin).contentType("application/json")
            .content(account("temporary","USER",false))).andExpect(status().isOk());
        mvc.perform(get(ADDRESSES).header("Authorization",token)).andExpect(status().isUnauthorized());
    }

    @Test void refreshRotatesAndLogoutRevokes() throws Exception {
        var login=login("reader");
        Cookie first=login.getCookie("refresh");
        var next=mvc.perform(post(AUTH+"refresh").header("X-Client","addressbook").cookie(first))
            .andExpect(status().isOk()).andReturn().getResponse();
        mvc.perform(post(AUTH+"refresh").header("X-Client","addressbook").cookie(first))
            .andExpect(status().isUnauthorized());
        mvc.perform(get(ADDRESSES).header("Authorization",bearer(login))).andExpect(status().isUnauthorized());
        mvc.perform(get(ADDRESSES).header("Authorization",bearer(next))).andExpect(status().isOk());
        mvc.perform(post(AUTH+"logout").header("X-Client","addressbook").cookie(next.getCookie("refresh")))
            .andExpect(status().isOk()).andExpect(cookie().maxAge("refresh",0));
        mvc.perform(get(ADDRESSES).header("Authorization",bearer(next))).andExpect(status().isUnauthorized());
    }

    @Test void incorrectPassword() throws Exception {
        mvc.perform(post(AUTH+"login").header("X-Client","addressbook").contentType("application/json")
            .content("{\"username\":\"admin\",\"password\":\"wrong-password\"}"))
            .andExpect(status().isUnauthorized()).andExpect(cookie().doesNotExist("refresh"));
    }
}
