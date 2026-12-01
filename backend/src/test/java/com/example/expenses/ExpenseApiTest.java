package com.example.expenses;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;
import java.util.UUID;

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

    // ---------- auth ----------

    @Test
    void protectedEndpointsRejectAnonymousRequests() throws Exception {
        mvc.perform(get("/api/expenses")).andExpect(status().isUnauthorized());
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
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void registerValidatesInput() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", "not-an-email", "password", "short"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    // ---------- CRUD ----------

    @Test
    void createReadUpdateDelete() throws Exception {
        String token = register(uniqueEmail());

        long id = createExpense(token, "Lunch", "12.50", "FOOD", "2026-11-10");

        mvc.perform(auth(get("/api/expenses/" + id), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Lunch"))
                .andExpect(jsonPath("$.category").value("FOOD"));

        mvc.perform(auth(put("/api/expenses/" + id), token).contentType(MediaType.APPLICATION_JSON)
                        .content(expenseJson("Team lunch", "15.00", "FOOD", "2026-11-11")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Team lunch"))
                .andExpect(jsonPath("$.amount").value(15.0));

        mvc.perform(auth(delete("/api/expenses/" + id), token)).andExpect(status().isNoContent());
        mvc.perform(auth(get("/api/expenses/" + id), token)).andExpect(status().isNotFound());
    }

    @Test
    void invalidExpenseReturnsFieldErrors() throws Exception {
        String token = register(uniqueEmail());
        mvc.perform(auth(post("/api/expenses"), token).contentType(MediaType.APPLICATION_JSON)
                        .content(expenseJson("", "-5", "FOOD", "2026-11-10")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.description").exists())
                .andExpect(jsonPath("$.fieldErrors.amount").exists());
    }

    @Test
    void usersCannotSeeOrModifyEachOthersExpenses() throws Exception {
        String alice = register(uniqueEmail());
        String bob = register(uniqueEmail());
        long id = createExpense(alice, "Alice's rent", "900.00", "HOUSING", "2026-11-01");

        mvc.perform(auth(get("/api/expenses/" + id), bob)).andExpect(status().isNotFound());
        mvc.perform(auth(delete("/api/expenses/" + id), bob)).andExpect(status().isNotFound());
        mvc.perform(auth(get("/api/expenses"), bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    // ---------- filtering, pagination, aggregation ----------

    @Test
    void filtersByCategoryAndDateRangeAndPaginates() throws Exception {
        String token = register(uniqueEmail());
        createExpense(token, "Groceries", "40.00", "FOOD", "2026-11-03");
        createExpense(token, "Bus pass", "20.00", "TRANSPORT", "2026-11-05");
        createExpense(token, "Dinner", "30.00", "FOOD", "2026-11-20");
        createExpense(token, "Old dinner", "99.00", "FOOD", "2026-10-02");

        mvc.perform(auth(get("/api/expenses").param("category", "FOOD"), token))
                .andExpect(jsonPath("$.totalElements").value(3));

        mvc.perform(auth(get("/api/expenses").param("from", "2026-11-01").param("to", "2026-11-30"), token))
                .andExpect(jsonPath("$.totalElements").value(3));

        mvc.perform(auth(get("/api/expenses").param("category", "FOOD")
                        .param("from", "2026-11-01").param("to", "2026-11-30"), token))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].description").value("Dinner")); // newest first

        mvc.perform(auth(get("/api/expenses").param("size", "2").param("page", "1"), token))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));

        mvc.perform(auth(get("/api/expenses").param("from", "2026-12-01").param("to", "2026-11-01"), token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void monthlySummaryTotalsByCategory() throws Exception {
        String token = register(uniqueEmail());
        createExpense(token, "Groceries", "40.00", "FOOD", "2026-11-03");
        createExpense(token, "Dinner", "30.50", "FOOD", "2026-11-20");
        createExpense(token, "Bus pass", "20.00", "TRANSPORT", "2026-11-05");
        createExpense(token, "October rent", "900.00", "HOUSING", "2026-10-31");

        mvc.perform(auth(get("/api/expenses/summary").param("month", "2026-11"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(90.5))
                .andExpect(jsonPath("$.count").value(3))
                .andExpect(jsonPath("$.byCategory.length()").value(2))
                .andExpect(jsonPath("$.byCategory[0].category").value("FOOD"))
                .andExpect(jsonPath("$.byCategory[0].total").value(70.5));
    }

    // ---------- helpers ----------

    private String register(String email) throws Exception {
        MvcResult res = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "password123"))))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    private long createExpense(String token, String description, String amount, String category, String date)
            throws Exception {
        MvcResult res = mvc.perform(auth(post("/api/expenses"), token).contentType(MediaType.APPLICATION_JSON)
                        .content(expenseJson(description, amount, category, date)))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(res.getResponse().getContentAsString()).get("id").asLong();
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder req, String token) {
        return req.header("Authorization", "Bearer " + token);
    }

    private String expenseJson(String description, String amount, String category, String date) throws Exception {
        return body(Map.of("description", description, "amount", new java.math.BigDecimal(amount),
                "category", category, "date", date));
    }

    private String body(Object o) throws Exception {
        return json.writeValueAsString(o);
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.com";
    }
}
