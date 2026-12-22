package ca.zishulin.ledger;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;

import io.restassured.RestAssured;
import io.restassured.config.JsonConfig;
import io.restassured.http.ContentType;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.specification.RequestSpecification;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

class LedgerApiIT extends AbstractIntegrationTest {

    @LocalServerPort
    int port;

    private String admin;
    private String alice;
    private String bob;
    private String aliceAccount;
    private String bobAccount;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.config = RestAssured.config().jsonConfig(
                JsonConfig.jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL));
        admin = login("admin", "admin-password-123");
        alice = registerAndLogin();
        bob = registerAndLogin();
        aliceAccount = openAccount(alice);
        bobAccount = openAccount(bob);
        deposit(aliceAccount, "100.00");
    }

    @Test
    void transferMovesMoneyOnceAndReplaysTheSameResponse() {
        String key = UUID.randomUUID().toString();
        String first = transfer(alice, key, aliceAccount, bobAccount, "30.00")
                .then().statusCode(201).header("Idempotent-Replayed", "false")
                .extract().path("transactionId");

        transfer(alice, key, aliceAccount, bobAccount, "30.00")
                .then().statusCode(201).header("Idempotent-Replayed", "true")
                .body("transactionId", equalTo(first));

        assertBalance(alice, aliceAccount, "70.00");
        assertBalance(bob, bobAccount, "30.00");
    }

    @Test
    void reusingAKeyForADifferentAmountIsRejected() {
        String key = UUID.randomUUID().toString();
        transfer(alice, key, aliceAccount, bobAccount, "10.00").then().statusCode(201);
        transfer(alice, key, aliceAccount, bobAccount, "11.00").then().statusCode(422);
        assertBalance(alice, aliceAccount, "90.00");
    }

    @Test
    void insufficientFundsChangesNothingAndIsAudited() {
        transfer(alice, UUID.randomUUID().toString(), aliceAccount, bobAccount, "100.01")
                .then().statusCode(422).body("detail", equalTo("Insufficient funds"));
        assertBalance(alice, aliceAccount, "100.00");
        as(admin).get("/api/v1/admin/audit-logs?size=100")
                .then().statusCode(200).body("items.details", hasItem("Insufficient funds"));
    }

    @Test
    void historyIsPagedAndFiltered() {
        transfer(alice, UUID.randomUUID().toString(), aliceAccount, bobAccount, "25.00").then().statusCode(201);

        as(alice).get("/api/v1/accounts/{a}/entries?size=1", aliceAccount)
                .then().statusCode(200)
                .body("items", hasSize(1))
                .body("totalElements", equalTo(2))
                .body("items[0].direction", equalTo("DEBIT"));
        as(alice).get("/api/v1/accounts/{a}/entries?direction=CREDIT&from=2000-01-01T00:00:00Z", aliceAccount)
                .then().statusCode(200)
                .body("totalElements", equalTo(1))
                .body("items[0].type", equalTo("DEPOSIT"));
        as(alice).get("/api/v1/accounts/{a}/entries?to=2000-01-01T00:00:00Z", aliceAccount)
                .then().statusCode(200).body("totalElements", equalTo(0));
        as(alice).get("/api/v1/accounts/{a}/entries?size=1000", aliceAccount).then().statusCode(400);
    }

    @Test
    void accessControl() {
        given().get("/api/v1/accounts").then().statusCode(401);
        as(bob).get("/api/v1/accounts/{a}", aliceAccount).then().statusCode(404);
        as(admin).get("/api/v1/accounts/{a}", aliceAccount).then().statusCode(200);
        as(alice).get("/api/v1/admin/audit-logs").then().statusCode(403);
        transfer(bob, UUID.randomUUID().toString(), aliceAccount, bobAccount, "1.00").then().statusCode(404);
        as(alice).get("/api/v1/accounts").then().statusCode(200).body("", hasSize(1));
    }

    @Test
    void invalidRequestsAreRejected() {
        transfer(alice, UUID.randomUUID().toString(), aliceAccount, bobAccount, "-5")
                .then().statusCode(400);
        transfer(alice, UUID.randomUUID().toString(), aliceAccount, bobAccount, "1.001")
                .then().statusCode(400);
        as(alice).contentType(ContentType.JSON)
                .body(Map.of("fromAccountNumber", aliceAccount, "toAccountNumber", bobAccount, "amount", 1))
                .post("/api/v1/transfers").then().statusCode(400);
        given().contentType(ContentType.JSON)
                .body(Map.of("username", "admin", "password", "wrong-password"))
                .post("/api/v1/auth/login").then().statusCode(401);
        given().contentType(ContentType.JSON)
                .body(Map.of("username", "admin", "password", "another-password"))
                .post("/api/v1/auth/register").then().statusCode(409);
    }

    @Test
    void healthAndApiDocsArePublic() {
        given().get("/actuator/health").then().statusCode(200);
        given().get("/v3/api-docs").then().statusCode(200);
    }

    private static RequestSpecification as(String token) {
        return given().auth().oauth2(token);
    }

    private static String login(String username, String password) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("username", username, "password", password))
                .post("/api/v1/auth/login")
                .then().statusCode(200).extract().path("accessToken");
    }

    private static String registerAndLogin() {
        String name = "u" + UUID.randomUUID().toString().substring(0, 12);
        given().contentType(ContentType.JSON)
                .body(Map.of("username", name, "password", "password-123456"))
                .post("/api/v1/auth/register").then().statusCode(201);
        return login(name, "password-123456");
    }

    private static String openAccount(String token) {
        return as(token).contentType(ContentType.JSON).body(Map.of("currency", "CAD"))
                .post("/api/v1/accounts")
                .then().statusCode(201).extract().path("accountNumber");
    }

    private void deposit(String account, String amount) {
        as(admin).contentType(ContentType.JSON)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .body(Map.of("accountNumber", account, "amount", new BigDecimal(amount)))
                .post("/api/v1/admin/deposits").then().statusCode(201);
    }

    private static io.restassured.response.Response transfer(String token, String key, String from, String to,
                                                             String amount) {
        return as(token).contentType(ContentType.JSON).header("Idempotency-Key", key)
                .body(Map.of("fromAccountNumber", from, "toAccountNumber", to, "amount", new BigDecimal(amount)))
                .post("/api/v1/transfers");
    }

    private static void assertBalance(String token, String account, String expected) {
        BigDecimal balance = as(token).get("/api/v1/accounts/{a}", account)
                .then().statusCode(200).extract().path("balance");
        org.assertj.core.api.Assertions.assertThat(balance).isEqualByComparingTo(expected);
    }
}
