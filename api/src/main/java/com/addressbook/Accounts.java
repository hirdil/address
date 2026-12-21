package com.addressbook;

import java.security.*;
import java.time.*;
import java.util.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
@Transactional
class Accounts {
    private final AccountRepository accounts;
    private final SessionRepository sessions;
    private final JwtEncoder encoder;
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(12);
    private final String dummy = bcrypt.encode(UUID.randomUUID().toString());
    private final SecureRandom rng = new SecureRandom();

    Accounts(AccountRepository accounts, SessionRepository sessions, JwtEncoder encoder, @Value("${ADMIN_PASSWORD:}") String initial) {
        this.accounts=accounts;
        this.sessions=sessions;
        this.encoder=encoder;
        if (accounts.count()==0) {
            if (!safe(initial)) throw new IllegalStateException("ADMIN_PASSWORD: 12+ characters, max 72 UTF-8 bytes");
            accounts.insertUnique("admin",bcrypt.encode(initial),"ADMIN",true);
        }
    }

    private boolean safe(String password) {
        return password!=null && password.strip().length()>=12 && password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=72;
    }

    record Login(@NotNull @Pattern(regexp="[a-z0-9._-]{3,40}") String username, @NotNull @Size(max=72) String password) {}
    record User(@NotNull @Pattern(regexp="[a-z0-9._-]{3,40}") String username,
                String password, @NotNull @Pattern(regexp="ADMIN|USER|VIEWER") String role, @NotNull Boolean enabled) {}
    record Profile(String username,String role,boolean enabled) {}
    record Token(String username,String role,String token,long expires) {}

    @GetMapping("/users")
    List<Profile> users() {
        return accounts.findAllByOrderByUsernameAsc().stream()
            .map(a -> new Profile(a.username,a.role,a.enabled)).toList();
    }

    @PostMapping("/users")
    void create(@Valid @RequestBody User u) {
        if (!safe(u.password())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (accounts.insertUnique(u.username(),bcrypt.encode(u.password()),u.role(),u.enabled())==0)
            throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @PutMapping("/users/{name}")
    void edit(@PathVariable String name,@Valid @RequestBody User u,Principal actor) {
        if (!name.equals(u.username()) || ((name.equals("admin") || name.equals(actor.getName()))
                && (!u.enabled() || !u.role().equals("ADMIN"))))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String hash=null;
        if (u.password()!=null && !u.password().isEmpty()) {
            if (!safe(u.password())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            hash=bcrypt.encode(u.password());
        }
        Account account=accounts.findByUsername(name)
            .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        account.role=u.role();
        account.enabled=u.enabled();
        if (hash!=null) account.hash=hash;
        sessions.revoke(account);
    }

    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private void cookie(HttpServletRequest req,HttpServletResponse res,String value,long seconds) {
        res.addHeader("Set-Cookie",ResponseCookie.from("refresh",value).path("/api/auth").httpOnly(true)
            .secure(req.isSecure()).sameSite("Strict").maxAge(seconds).build().toString());
    }

    private Token issue(Account account,Instant limit,HttpServletRequest req,HttpServletResponse res) {
        byte[] bytes=new byte[32];
        rng.nextBytes(bytes);
        String secret=HexFormat.of().formatHex(bytes);
        UUID id=UUID.randomUUID();
        sessions.save(new LoginSession(id,account,digest(secret),limit));
        String name=account.getUsername();
        String role=account.getRole();
        Instant now=Instant.now();
        Instant end=now.plusSeconds(300).isBefore(limit)?now.plusSeconds(300):limit;
        var claims=JwtClaimsSet.builder().subject(name).id(id.toString()).issuedAt(now).expiresAt(end).claim("role",role).build();
        var header=JwsHeader.with(MacAlgorithm.HS256).build();
        String jwt=encoder.encode(JwtEncoderParameters.from(header,claims)).getTokenValue();
        cookie(req,res,secret,Duration.between(now,limit).getSeconds());
        req.setAttribute("actor",name);
        return new Token(name,role,jwt,limit.toEpochMilli());
    }

    // Browsers must send a non-simple header. Cross-origin preflight is not enabled.
    @PostMapping(value="/auth/login",headers="X-Client=addressbook")
    Token login(@Valid @RequestBody Login input,HttpServletRequest req,HttpServletResponse res,
                @CookieValue(name="refresh",defaultValue="") String old) {
        req.setAttribute("actor",input.username());
        var account=accounts.findByUsernameAndEnabledTrue(input.username());
        String hash=account.map(a->a.hash).orElse(dummy);
        if (!safe(input.password()) || !bcrypt.matches(input.password(),hash) || account.isEmpty())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        sessions.purge(Instant.now());
        sessions.consume(digest(old));
        return issue(account.get(),Instant.now().plusSeconds(1800),req,res);
    }

    @PostMapping(value="/auth/refresh",headers="X-Client=addressbook")
    Token refresh(@CookieValue(name="refresh",defaultValue="") String secret,HttpServletRequest req,HttpServletResponse res) {
        var session=sessions.findByDigest(digest(secret))
            .filter(s->s.expires.isAfter(Instant.now().plusSeconds(1)))
            .orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        Account account=accounts.findByUsernameAndEnabledTrue(session.account.getUsername())
            .orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (sessions.consume(session.digest)!=1)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return issue(account,session.expires,req,res);
    }

    @PostMapping(value="/auth/logout",headers="X-Client=addressbook")
    void logout(@CookieValue(name="refresh",defaultValue="") String secret,HttpServletRequest req,HttpServletResponse res) {
        String key=digest(secret);
        sessions.findByDigest(key).ifPresent(s->req.setAttribute("actor",s.account.getUsername()));
        sessions.consume(key);
        cookie(req,res,"",0);
    }
}
