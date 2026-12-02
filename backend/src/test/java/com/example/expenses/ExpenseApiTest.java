package com.example.expenses;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ExpenseApiTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private record Session(String token, String refreshToken, String email) {}

    // =====================================================================
    // auth
    // =====================================================================

    @Test
    void protectedEndpointsRejectAnonymousRequests() throws Exception {
        mvc.perform(get("/api/expenses")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/categories")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/expenses").header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registerRejectsDuplicateEmailAndLoginChecksPassword() throws Exception {
        String email = uniqueEmail();
        register(email);

        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "password123"))))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "wrong-password"))))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "password123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty());
    }

    @Test
    void registerValidatesInput() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", "not-an-email", "password", "short"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    void refreshTokensRotateAndCanBeRevoked() throws Exception {
        Session s = register(uniqueEmail());

        MvcResult refreshed = mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("refreshToken", s.refreshToken()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();
        String newRefresh = tree(refreshed).get("refreshToken").asText();
        assertThat(newRefresh).isNotEqualTo(s.refreshToken());

        // The old token is single-use.
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("refreshToken", s.refreshToken()))))
                .andExpect(status().isUnauthorized());

        // Logging out revokes the current one.
        mvc.perform(post("/api/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("refreshToken", newRefresh))))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("refreshToken", newRefresh))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void changingPasswordRevokesSessionsAndSwitchesCredentials() throws Exception {
        String email = uniqueEmail();
        Session s = register(email);

        mvc.perform(auth(post("/api/account/password"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("currentPassword", "nope-nope", "newPassword", "new-password-1"))))
                .andExpect(status().isBadRequest());

        mvc.perform(auth(post("/api/account/password"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("currentPassword", "password123", "newPassword", "new-password-1"))))
                .andExpect(status().isNoContent());

        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("refreshToken", s.refreshToken()))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "password123"))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "new-password-1"))))
                .andExpect(status().isOk());
    }

    @Test
    void deletingAccountRemovesItAndItsData() throws Exception {
        String email = uniqueEmail();
        Session s = register(email);
        long food = categoryId(s.token(), "Food");
        createExpense(s.token(), "Lunch", "10.00", "EXPENSE", food, "2026-11-10");

        mvc.perform(auth(delete("/api/account"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("password", "wrong-password"))))
                .andExpect(status().isBadRequest());

        mvc.perform(auth(delete("/api/account"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("password", "password123"))))
                .andExpect(status().isNoContent());

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "password123"))))
                .andExpect(status().isUnauthorized());
    }

    // =====================================================================
    // categories
    // =====================================================================

    @Test
    void newAccountsGetDefaultCategories() throws Exception {
        Session s = register(uniqueEmail());
        mvc.perform(auth(get("/api/categories"), s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(9))
                .andExpect(jsonPath("$[?(@.name=='Food')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.name=='Income')]").isNotEmpty());
    }

    @Test
    void categoriesCanBeCreatedRenamedAndMustBeUnique() throws Exception {
        Session s = register(uniqueEmail());

        MvcResult created = mvc.perform(auth(post("/api/categories"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("name", "Pets", "color", "#112233", "icon", "🐾"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Pets"))
                .andReturn();
        long id = tree(created).get("id").asLong();

        mvc.perform(auth(post("/api/categories"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("name", "pets", "color", "#112233"))))
                .andExpect(status().isConflict());

        mvc.perform(auth(post("/api/categories"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("name", "Bad colour", "color", "red"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.color").exists());

        mvc.perform(auth(put("/api/categories/" + id), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("name", "Pet care", "color", "#445566"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Pet care"));
    }

    @Test
    void deletingACategoryInUseNeedsAReassignmentTarget() throws Exception {
        Session s = register(uniqueEmail());
        long food = categoryId(s.token(), "Food");
        long other = categoryId(s.token(), "Other");
        long expenseId = createExpense(s.token(), "Snack", "4.00", "EXPENSE", food, "2026-11-10");

        mvc.perform(auth(delete("/api/categories/" + food), s.token())).andExpect(status().isConflict());

        mvc.perform(auth(delete("/api/categories/" + food).param("reassignTo", String.valueOf(other)), s.token()))
                .andExpect(status().isNoContent());

        mvc.perform(auth(get("/api/expenses/" + expenseId), s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category.name").value("Other"));
    }

    // =====================================================================
    // expenses: CRUD, validation, isolation
    // =====================================================================

    @Test
    void createReadUpdateDelete() throws Exception {
        Session s = register(uniqueEmail());
        long food = categoryId(s.token(), "Food");

        long id = createExpense(s.token(), "Lunch", "12.50", "EXPENSE", food, "2026-11-10");

        mvc.perform(auth(get("/api/expenses/" + id), s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Lunch"))
                .andExpect(jsonPath("$.category.name").value("Food"))
                .andExpect(jsonPath("$.type").value("EXPENSE"));

        mvc.perform(auth(put("/api/expenses/" + id), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(expenseJson("Team lunch", "15.00", "EXPENSE", food, "2026-11-11")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Team lunch"))
                .andExpect(jsonPath("$.amount").value(15.0));

        mvc.perform(auth(delete("/api/expenses/" + id), s.token())).andExpect(status().isNoContent());
        mvc.perform(auth(get("/api/expenses/" + id), s.token())).andExpect(status().isNotFound());
    }

    @Test
    void invalidExpenseReturnsFieldErrors() throws Exception {
        Session s = register(uniqueEmail());
        long food = categoryId(s.token(), "Food");
        mvc.perform(auth(post("/api/expenses"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(expenseJson("", "-5", "EXPENSE", food, "2026-11-10")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.description").exists())
                .andExpect(jsonPath("$.fieldErrors.amount").exists());
    }

    @Test
    void usersCannotSeeOrModifyEachOthersData() throws Exception {
        Session alice = register(uniqueEmail());
        Session bob = register(uniqueEmail());
        long aliceFood = categoryId(alice.token(), "Food");
        long id = createExpense(alice.token(), "Alice's rent", "900.00", "EXPENSE", aliceFood, "2026-11-01");

        mvc.perform(auth(get("/api/expenses/" + id), bob.token())).andExpect(status().isNotFound());
        mvc.perform(auth(delete("/api/expenses/" + id), bob.token())).andExpect(status().isNotFound());
        mvc.perform(auth(get("/api/expenses"), bob.token()))
                .andExpect(jsonPath("$.totalElements").value(0));

        // Bob can't attach his own expense to Alice's category, or touch her category.
        mvc.perform(auth(post("/api/expenses"), bob.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(expenseJson("Sneaky", "1.00", "EXPENSE", aliceFood, "2026-11-01")))
                .andExpect(status().isBadRequest());
        mvc.perform(auth(delete("/api/categories/" + aliceFood), bob.token())).andExpect(status().isNotFound());
    }

    // =====================================================================
    // expenses: search, filters, sorting, pagination
    // =====================================================================

    @Test
    void filtersSearchesSortsAndPaginates() throws Exception {
        Session s = register(uniqueEmail());
        long food = categoryId(s.token(), "Food");
        long transport = categoryId(s.token(), "Transport");
        createExpense(s.token(), "Groceries", "40.00", "EXPENSE", food, "2026-11-03");
        createExpense(s.token(), "Bus pass", "20.00", "EXPENSE", transport, "2026-11-05");
        createExpense(s.token(), "Dinner out", "30.00", "EXPENSE", food, "2026-11-20");
        createExpense(s.token(), "Old dinner", "99.00", "EXPENSE", food, "2026-10-02");

        mvc.perform(auth(get("/api/expenses").param("categoryId", String.valueOf(food)), s.token()))
                .andExpect(jsonPath("$.totalElements").value(3));

        mvc.perform(auth(get("/api/expenses").param("from", "2026-11-01").param("to", "2026-11-30"), s.token()))
                .andExpect(jsonPath("$.totalElements").value(3));

        // text search is case-insensitive and matches part of the description
        mvc.perform(auth(get("/api/expenses").param("q", "DINNER"), s.token()))
                .andExpect(jsonPath("$.totalElements").value(2));

        // wildcards are matched literally, not as patterns
        mvc.perform(auth(get("/api/expenses").param("q", "%"), s.token()))
                .andExpect(jsonPath("$.totalElements").value(0));

        mvc.perform(auth(get("/api/expenses").param("minAmount", "25").param("maxAmount", "50"), s.token()))
                .andExpect(jsonPath("$.totalElements").value(2));

        // default order: newest first
        mvc.perform(auth(get("/api/expenses").param("from", "2026-11-01"), s.token()))
                .andExpect(jsonPath("$.content[0].description").value("Dinner out"));

        mvc.perform(auth(get("/api/expenses").param("sort", "amount").param("dir", "asc"), s.token()))
                .andExpect(jsonPath("$.content[0].description").value("Bus pass"));

        mvc.perform(auth(get("/api/expenses").param("sort", "description").param("dir", "asc"), s.token()))
                .andExpect(jsonPath("$.content[0].description").value("Bus pass"));

        mvc.perform(auth(get("/api/expenses").param("sort", "category").param("dir", "asc"), s.token()))
                .andExpect(status().isOk());

        mvc.perform(auth(get("/api/expenses").param("size", "2").param("page", "1"), s.token()))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));

        mvc.perform(auth(get("/api/expenses").param("from", "2026-12-01").param("to", "2026-11-01"), s.token()))
                .andExpect(status().isBadRequest());
        mvc.perform(auth(get("/api/expenses").param("minAmount", "50").param("maxAmount", "10"), s.token()))
                .andExpect(status().isBadRequest());
    }

    // =====================================================================
    // reports: summary and trend
    // =====================================================================

    @Test
    void summaryAndTrendSeparateIncomeFromSpending() throws Exception {
        Session s = register(uniqueEmail());
        long food = categoryId(s.token(), "Food");
        long transport = categoryId(s.token(), "Transport");
        long housing = categoryId(s.token(), "Housing");
        long income = categoryId(s.token(), "Income");
        createExpense(s.token(), "Groceries", "40.00", "EXPENSE", food, "2026-11-03");
        createExpense(s.token(), "Dinner", "30.50", "EXPENSE", food, "2026-11-20");
        createExpense(s.token(), "Bus pass", "20.00", "EXPENSE", transport, "2026-11-05");
        createExpense(s.token(), "Salary", "2000.00", "INCOME", income, "2026-11-01");
        createExpense(s.token(), "October rent", "900.00", "EXPENSE", housing, "2026-10-31");

        mvc.perform(auth(get("/api/expenses/summary").param("month", "2026-11"), s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expenses").value(90.5))
                .andExpect(jsonPath("$.income").value(2000.0))
                .andExpect(jsonPath("$.net").value(1909.5))
                .andExpect(jsonPath("$.expenseCount").value(3))
                .andExpect(jsonPath("$.previousExpenses").value(900.0))
                .andExpect(jsonPath("$.byCategory.length()").value(2))   // income isn't a spending category
                .andExpect(jsonPath("$.byCategory[0].name").value("Food"))
                .andExpect(jsonPath("$.byCategory[0].total").value(70.5));

        mvc.perform(auth(get("/api/expenses/trend").param("months", "3").param("to", "2026-11"), s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].month").value("2026-09"))
                .andExpect(jsonPath("$[0].expenses").value(0))
                .andExpect(jsonPath("$[1].month").value("2026-10"))
                .andExpect(jsonPath("$[1].expenses").value(900.0))
                .andExpect(jsonPath("$[2].month").value("2026-11"))
                .andExpect(jsonPath("$[2].expenses").value(90.5))
                .andExpect(jsonPath("$[2].income").value(2000.0));
    }

    // =====================================================================
    // budgets
    // =====================================================================

    @Test
    void budgetsTrackSpendingAndAreUniquePerCategory() throws Exception {
        Session s = register(uniqueEmail());
        long food = categoryId(s.token(), "Food");
        createExpense(s.token(), "Groceries", "40.00", "EXPENSE", food, "2026-11-03");
        createExpense(s.token(), "Dinner", "30.50", "EXPENSE", food, "2026-11-20");

        mvc.perform(auth(put("/api/budgets"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("categoryId", food, "monthlyLimit", new BigDecimal("100.00")))))
                .andExpect(status().isOk());
        // setting it again updates rather than duplicating
        mvc.perform(auth(put("/api/budgets"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("categoryId", food, "monthlyLimit", new BigDecimal("120.00")))))
                .andExpect(status().isOk());

        MvcResult list = mvc.perform(auth(get("/api/budgets").param("month", "2026-11"), s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].monthlyLimit").value(120.0))
                .andExpect(jsonPath("$[0].spent").value(70.5))
                .andExpect(jsonPath("$[0].category.name").value("Food"))
                .andReturn();
        long budgetId = tree(list).get(0).get("id").asLong();

        // another month has no spending
        mvc.perform(auth(get("/api/budgets").param("month", "2026-09"), s.token()))
                .andExpect(jsonPath("$[0].spent").value(0));

        mvc.perform(auth(put("/api/budgets"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("categoryId", food, "monthlyLimit", new BigDecimal("0")))))
                .andExpect(status().isBadRequest());

        mvc.perform(auth(delete("/api/budgets/" + budgetId), s.token())).andExpect(status().isNoContent());
        mvc.perform(auth(get("/api/budgets"), s.token())).andExpect(jsonPath("$.length()").value(0));
    }

    // =====================================================================
    // recurring
    // =====================================================================

    @Test
    void recurringRulesGenerateEntriesAndCanBePausedAndDeleted() throws Exception {
        Session s = register(uniqueEmail());
        long housing = categoryId(s.token(), "Housing");
        LocalDate start = LocalDate.now().minusMonths(2);

        MvcResult created = mvc.perform(auth(post("/api/recurring"), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of(
                                "description", "Rent", "amount", new BigDecimal("500.00"), "type", "EXPENSE",
                                "categoryId", housing, "frequency", "MONTHLY", "startDate", start.toString()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nextDue").value(start.plusMonths(3).toString()))
                .andReturn();
        long ruleId = tree(created).get("id").asLong();

        // start, +1 month and +2 months are all on or before today
        mvc.perform(auth(get("/api/expenses"), s.token()))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].recurring").value(true));

        mvc.perform(auth(put("/api/recurring/" + ruleId), s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("description", "Rent", "amount", new BigDecimal("550.00"),
                                "type", "EXPENSE", "categoryId", housing, "active", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.amount").value(550.0));

        mvc.perform(auth(delete("/api/recurring/" + ruleId), s.token())).andExpect(status().isNoContent());
        mvc.perform(auth(get("/api/recurring"), s.token())).andExpect(jsonPath("$.length()").value(0));
        // entries that were already created stay
        mvc.perform(auth(get("/api/expenses"), s.token())).andExpect(jsonPath("$.totalElements").value(3));
    }

    // =====================================================================
    // CSV export / import
    // =====================================================================

    @Test
    void exportContainsTheFilteredRows() throws Exception {
        Session s = register(uniqueEmail());
        long food = categoryId(s.token(), "Food");
        createExpense(s.token(), "Groceries", "40.00", "EXPENSE", food, "2026-11-03");
        createExpense(s.token(), "=SUM(A1)", "5.00", "EXPENSE", food, "2026-10-03");

        String csv = mvc.perform(auth(get("/api/expenses/export"), s.token()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("date,type,description,amount,category");
        assertThat(csv).contains("2026-11-03,EXPENSE,Groceries,40.00,Food");
        assertThat(csv).contains("'=SUM(A1)"); // formula-looking text is neutralised

        String filtered = mvc.perform(auth(get("/api/expenses/export").param("from", "2026-11-01"), s.token()))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(filtered).contains("Groceries").doesNotContain("SUM(A1)");
    }

    @Test
    void importValidatesEveryRowAndOnlySavesCleanFiles() throws Exception {
        Session s = register(uniqueEmail());

        String messy = """
                date,type,description,amount,category
                2026-11-02,EXPENSE,Coffee,3.50,Food
                2026-11-03,EXPENSE,Bad amount,abc,Food
                2026-11-04,INCOME,Gift,50,Nonexistent
                """;
        mvc.perform(csvUpload(s.token(), messy, true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(3))
                .andExpect(jsonPath("$.validRows").value(1))
                .andExpect(jsonPath("$.imported").value(0))
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[0].row").value(3))
                .andExpect(jsonPath("$.errors[1].row").value(4));

        // committing a file with errors saves nothing
        mvc.perform(csvUpload(s.token(), messy, false))
                .andExpect(jsonPath("$.imported").value(0));
        mvc.perform(auth(get("/api/expenses"), s.token())).andExpect(jsonPath("$.totalElements").value(0));

        String clean = """
                date,type,description,amount,category
                2026-11-02,EXPENSE,Coffee,3.50,food
                2026-11-03,INCOME,Gift,50,Income
                """;
        mvc.perform(csvUpload(s.token(), clean, true))
                .andExpect(jsonPath("$.validRows").value(2))
                .andExpect(jsonPath("$.imported").value(0))
                .andExpect(jsonPath("$.preview.length()").value(2));
        mvc.perform(auth(get("/api/expenses"), s.token())).andExpect(jsonPath("$.totalElements").value(0));

        mvc.perform(csvUpload(s.token(), clean, false))
                .andExpect(jsonPath("$.imported").value(2));
        mvc.perform(auth(get("/api/expenses"), s.token())).andExpect(jsonPath("$.totalElements").value(2));

        // a file without the required columns is rejected outright
        mvc.perform(csvUpload(s.token(), "foo,bar\n1,2\n", true)).andExpect(status().isBadRequest());
    }

    // =====================================================================
    // helpers
    // =====================================================================

    private Session register(String email) throws Exception {
        MvcResult res = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "password123"))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode node = tree(res);
        return new Session(node.get("token").asText(), node.get("refreshToken").asText(), email);
    }

    private long categoryId(String token, String name) throws Exception {
        MvcResult res = mvc.perform(auth(get("/api/categories"), token)).andExpect(status().isOk()).andReturn();
        for (JsonNode c : tree(res)) {
            if (c.get("name").asText().equalsIgnoreCase(name)) return c.get("id").asLong();
        }
        throw new AssertionError("No category named " + name);
    }

    private long createExpense(String token, String description, String amount, String type,
                               long categoryId, String date) throws Exception {
        MvcResult res = mvc.perform(auth(post("/api/expenses"), token).contentType(MediaType.APPLICATION_JSON)
                        .content(expenseJson(description, amount, type, categoryId, date)))
                .andExpect(status().isCreated())
                .andReturn();
        return tree(res).get("id").asLong();
    }

    private MockHttpServletRequestBuilder csvUpload(String token, String content, boolean dryRun) {
        MockMultipartFile file = new MockMultipartFile("file", "import.csv", "text/csv",
                content.getBytes(StandardCharsets.UTF_8));
        return auth(multipart("/api/expenses/import").file(file).param("dryRun", String.valueOf(dryRun)), token);
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder req, String token) {
        return req.header("Authorization", "Bearer " + token);
    }

    private String expenseJson(String description, String amount, String type, long categoryId, String date)
            throws Exception {
        return body(Map.of("description", description, "amount", new BigDecimal(amount), "type", type,
                "categoryId", categoryId, "date", date));
    }

    private JsonNode tree(MvcResult res) throws Exception {
        return json.readTree(res.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String body(Object o) throws Exception {
        return json.writeValueAsString(o);
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.com";
    }
}
