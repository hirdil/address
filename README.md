# Címtár

Magyar lakcímek egyszerű helyi nyilvántartása. Egy bejegyzés egy névhez tartozó címet tárol. Egy név többször is szerepelhet. A lista induláskor üres.

## Indítás

Nyiss terminált a projekt gyökérkönyvtárában. Docker Desktop vagy Docker Engine és Compose v2 szükséges.

Az első indítás előtt hozz létre egy **.env** fájlt a compose.yaml mellett. A fájl első sorába írd az ADMIN_PASSWORD= szöveget, utána a saját véletlenszerű jelszavadat (legalább 12 karakter, legfeljebb 72 UTF-8 bájt). Új adatbázishoz állíts be külön DB_PASSWORD értéket is. Bash alatt új telepítéshez egyszeri generálás:

    (umask 077; set -C; printf 'ADMIN_PASSWORD=%s\nDB_PASSWORD=%s\n' "$(openssl rand -hex 24)" "$(openssl rand -hex 24)" > .env)

Őrizd meg biztonságosan a fájlt. Az első felhasználó neve admin. Az ADMIN_PASSWORD csak üres fióktábla esetén állítja be a jelszót. Utána a Felhasználók menüben módosíthatod. A bootstrap értéket ekkor cseréld a .env fájlban egy másik véletlen értékre. Korábbi telepítés frissítésénél tartsd meg a projekt mappanevét, az adatbáziskötetet és a korábbi DB_PASSWORD beállítást. Frissítés előtt készíts mentést. A Flyway V2 migráció a meglévő címek mellett létrehozza az új táblákat.

Opcionális gyorsindítás, ha már van saját, a React felületet is tartalmazó app.jar fájlod a projekt gyökerében (x86-64 Linux konténerek). A Git-tároló csak a forrást tartalmazza.

    docker compose -f compose.yaml -f quick.yaml up -d --build

Fordítás a forrásból és indítás (kódváltoztatás után ezt használd):

    docker compose up -d --build

A két változat ugyanazt az adatbázist használja. Az első indításhoz internet szükséges. A felület a http://localhost:8080 címen érhető el. Az indulás néhány másodpercig tarthat.

    docker compose logs -f app
    docker compose down

A leállítás megőrzi az adatokat a PostgreSQL kötetén. A down -v törli az adatokat is! Az első indítás előtt a .env fájlban állítható be másik port (PORT=8090) és adatbázisjelszó (DB_PASSWORD). Meglévő kötet jelszava ettől nem módosul.

## REST API

A védett végpontokon küldj Authorization fejléctípust Bearer tokennel. Bash példa jq használatával:

    read -rs -p 'Admin jelszó: ' PASS
    TOKEN=$(printf '%s' "$PASS" | jq -Rs '{username:"admin", password:.}' | curl -fsS -H 'X-Client: lakcim' -H 'Content-Type: application/json' --data-binary @- http://localhost:8080/api/auth/login | jq -er .token)
    unset PASS
    curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/addresses

A POST /api/auth/login, /api/auth/refresh és /api/auth/logout hívásokhoz kötelező az X-Client: lakcim fejléc. A frissítéshez és kilépéshez küldd vissza a legutóbbi HttpOnly, SameSite=Strict refresh sütit. Frissítéskor a régi tokenpár érvényét veszti. A válaszban a token a JWT, az expires a munkamenet vége Unix ezredmásodpercben. Hibás vagy lejárt hitelesítés esetén 401, jogosultság hiányában 403 a válasz.

A VIEWER olvashat és kereshet. A USER emellett létrehozhat és szerkeszthet. Az ADMIN törölhet és kezelheti a fiókokat. GET /api/users listáz, POST /api/users létrehoz, PUT /api/users/{name} módosít. A mezők username, password, role és enabled (logikai érték). A név 3–40 kisbetű, szám, pont, aláhúzás vagy kötőjel lehet. Szerkesztéskor az üres jelszó megtartja a régit. A mentés visszavonja a fiók munkameneteit. Az admin alapfiók nem tiltható le.

| Metódus | Útvonal | Eredmény |
|---|---|---|
| GET | /api/addresses | Teljes lista, legújabb elöl |
| GET | /api/addresses?q=budapest | Részszöveges keresés |
| GET | /api/addresses/{id} | Egy bejegyzés |
| POST | /api/addresses | Létrehozás, 201 és generált id |
| PUT | /api/addresses/{id} | Teljes csere a POST öt mezőjével, 200 |
| DELETE | /api/addresses/{id} | Végleges törlés, 204 |

Minden mező kötelező. A zip négy számjegyből álló szöveg, az első számjegy 1–9. A kind értéke Állandó vagy Ideiglenes. Maximális hossz névnél 120, településnél 100, utca és házszám esetén 180 karakter. Hibás adatnál 400, hiányzó rekordnál 404 a válasz. A cím valódiságát a rendszer nem ellenőrzi.

## Fejlesztés és teszt

Java 21, Spring Boot, Spring Data JPA, Hibernate ORM, Flyway és PostgreSQL 17. A Maven projektleíró az api/pom.xml. A lakcímek, felhasználók és munkamenetek kezelését három JpaRepository végzi. Az egyidejű fióklétrehozás kezeléséhez az AccountRepository natív INSERT ... ON CONFLICT DO NOTHING lekérdezést használ. A Hibernate induláskor ellenőrzi a Flyway által kezelt sémát (ddl-auto=validate). A React felületet a Vite fordítja, a Dockerfile a kész fájlokat a Spring Boot JAR-ba másolja. Az adatbázis változásait új SQL migrációban add meg az api/src/main/resources/db/migration alatt.

### Automatikus REST-tesztek

A projekt gyökeréből JDK 21 és Maven 3.9 használatával:

    mvn -f api/pom.xml test

A JUnit 5 tesztek @WebMvcTest és MockMvc segítségével a REST-vezérlőket és a Spring Security szűrőit vizsgálják. A három repository helyén Mockito tesztobjektumok működnek. Külön teszt ellenőrzi, hogy mindhárom repository Mockito mock. A tesztekhez nem kell adatbázis, Docker vagy .env fájl. A lekérdezések és a perzisztencia ellenőrzésére a külön indítható PostgreSQL-integrációs teszt szolgál. A jelentések az api/target/surefire-reports könyvtárban találhatók.

A tesztek a lakcímek létrehozását, listázását, keresését, módosítását, törlését, a mezők validációját, a hibakódokat, a szerepköröket, a fiókkezelést és a tokenek érvénytelenítését ellenőrzik. A Maven package és a forrásból végzett Docker-build is futtatja őket.

### PostgreSQL integrációs ellenőrzés

Kizárólag helyi tesztpéldányon futtasd a python3 test.py parancsot. A teszt bekéri az admin jelszavát, ha nincs ADMIN_PASSWORD környezeti változó. Teszteli a jogosultságokat, tokenfrissítést és a REST műveleteket. A próbacímet törli, két letiltott tesztfiókot hagy maga után. Egyedi portnál a PORT környezeti változót a tesztnek is add át.

## Biztonsági határok

Spring Security, BCrypt (12), 5 perces JWT, 30 perces fix munkamenet. A felület memóriában tartja a JWT-t, így újratöltéskor ismét be kell jelentkezni. A frissítés igény szerint történik. Egy böngészőben egy aktív fiókot használj. Az aláírókulcs induláskor újragenerálódik. A szerver a frissítő tokeneknek csak a lenyomatát tárolja.

A docker compose logs app parancs kimenetében az audit sorokban a vezérlőhöz eljutó kérések felhasználója, művelete, útvonalmintája, azonosítója és státusza szerepel. Ez nem manipulációbiztos napló. A biztonsági szűrőben elutasított kérések nem mind kerülnek bele.

A csomag helyi HTTP-használatra készült, a webport csak localhoston elérhető. Minden bejelentkezett fiók az összes címet olvashatja. Hálózati vagy éles használat előtt állíts be HTTPS-t, Secure sütit, bejelentkezési próbálkozáskorlátozást, védett titok- és naplókezelést, mentéseket és adatmegőrzési szabályokat. A .env fájlt ne oszd meg.
