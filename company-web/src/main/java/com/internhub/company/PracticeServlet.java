package com.internhub.company;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

@WebServlet(urlPatterns = {"/practices", "/practices/view", "/practices/evaluation"})
public class PracticeServlet extends HttpServlet {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String ROOT = "/api/company/practices";
    private static final boolean FACULTY = false;
    private int pageSize;

    @Override public void init() throws ServletException {
        Properties properties = new Properties();
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            if (stream == null) throw new IOException("Missing configuration");
            properties.load(stream);
            pageSize = Integer.parseInt(properties.getProperty("tracking.page-size", "10").trim());
            if (pageSize < 1 || pageSize > 50) throw new IllegalArgumentException("Invalid page size");
        } catch (IOException | IllegalArgumentException exception) {
            throw new ServletException("Invalid practice tracking configuration", exception);
        }
    }

    private BackendAuthClient client(HttpServletRequest request) {
        return (BackendAuthClient) request.getSession(false).getAttribute(PortalSecurity.CLIENT);
    }
    private Integer page(String supplied) {
        if (supplied == null) return 0;
        try { int value = Integer.parseInt(supplied); return value >= 0 ? value : null; }
        catch (NumberFormatException exception) { return null; }
    }
    private Long id(String supplied) {
        try { long value = Long.parseLong(supplied); return value > 0 ? value : null; }
        catch (RuntimeException exception) { return null; }
    }
    private boolean status(HttpServletRequest request, HttpServletResponse response, int status) throws IOException {
        if (status == 200) return true;
        if (status == 401) {
            request.getSession().invalidate();
            response.sendRedirect(request.getContextPath() + "/login");
        } else if (status == 403 || status == 404) response.sendError(status);
        else response.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo.");
        return false;
    }
    private void failure(HttpServletRequest request, HttpServletResponse response, IOException exception) throws IOException {
        if (exception instanceof BackendAuthClient.BackendException backend && !status(request, response, backend.status)) return;
        response.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo.");
    }
    private Map<?, ?> map(JsonNode node) { return MAPPER.convertValue(node, Map.class); }

    @Override protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        String path = request.getServletPath();
        if (path.equals("/practices/evaluation")) { response.sendError(405); return; }
        try {
            if (path.equals("/practices")) {
                Integer page = page(request.getParameter("page"));
                if (page == null) { response.sendError(400); return; }
                var result = client(request).get(ROOT + "?page=" + page + "&size=" + pageSize);
                if (!status(request, response, result.status())) return;
                if (result.body() == null) { response.sendError(503); return; }
                request.setAttribute("listing", map(result.body()));
                request.getRequestDispatcher("/WEB-INF/views/practice-list.jsp").forward(request, response);
                return;
            }
            Long id = id(request.getParameter("id"));
            Integer entriesPage = page(request.getParameter("entriesPage"));
            if (id == null || entriesPage == null) { response.sendError(400); return; }
            if (!load(request, response, id, entriesPage)) return;
            JsonNode detail = (JsonNode) request.getAttribute("detailNode");
            request.setAttribute("form", map(detail.path(FACULTY ? "facultyEvaluation" : "companyEvaluation")));
            request.setAttribute("saved", "1".equals(request.getParameter("saved")));
            show(request, response);
        } catch (IOException exception) { failure(request, response, exception); }
    }

    private boolean load(HttpServletRequest request, HttpServletResponse response, long id, int entriesPage) throws IOException {
        var detail = client(request).get(ROOT + "/" + id);
        if (!status(request, response, detail.status())) return false;
        if (detail.body() == null || !detail.body().path("gradeMin").canConvertToInt()
                || !detail.body().path("gradeMax").canConvertToInt()
                || detail.body().path("gradeMin").asInt() > detail.body().path("gradeMax").asInt()) {
            response.sendError(503); return false;
        }
        var entries = client(request).get(ROOT + "/" + id + "/entries?page=" + entriesPage + "&size=" + pageSize);
        if (!status(request, response, entries.status())) return false;
        if (entries.body() == null) { response.sendError(503); return false; }
        request.setAttribute("detailNode", detail.body());
        request.setAttribute("detail", map(detail.body()));
        request.setAttribute("entries", map(entries.body()));
        request.setAttribute("applicationId", id);
        request.setAttribute("entriesPage", entriesPage);
        request.setAttribute("facultyMode", FACULTY);
        return true;
    }
    private void show(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        request.getRequestDispatcher("/WEB-INF/views/practice-detail.jsp").forward(request, response);
    }

    @Override protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");
        if (!PortalSecurity.valid(request.getSession(false), request.getParameter("csrf"))) { response.sendError(403); return; }
        if (!request.getServletPath().equals("/practices/evaluation")) { response.sendError(405); return; }
        Long id = id(request.getParameter("id"));
        Integer entriesPage = page(request.getParameter("entriesPage"));
        Integer revision = page(request.getParameter("revision"));
        if (id == null || entriesPage == null || revision == null || request.getParameter("revision") == null) {
            response.sendError(400); return;
        }
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("feedback", Optional.ofNullable(request.getParameter("feedback")).orElse(""));
        form.put("grade", Optional.ofNullable(request.getParameter("grade")).orElse(""));
        form.put("revision", revision);
        try {
            if (!load(request, response, id, entriesPage)) return;
            JsonNode detail = (JsonNode) request.getAttribute("detailNode");
            String feedback = ((String) form.get("feedback")).strip();
            String gradeText = ((String) form.get("grade")).strip();
            Integer grade = null;
            String error = null;
            if (feedback.length() > 5000 || (!FACULTY && feedback.isBlank())) error = "Unesite komentar u okviru navedenog ograničenja.";
            try {
                if (!gradeText.isEmpty()) grade = Integer.valueOf(gradeText);
                if ((FACULTY && grade == null) || (grade != null && (grade < detail.path("gradeMin").asInt() || grade > detail.path("gradeMax").asInt())))
                    error = "Unesite cjelobrojnu ocjenu u prikazanom rasponu.";
            } catch (NumberFormatException exception) { error = "Unesite cjelobrojnu ocjenu u prikazanom rasponu."; }
            if (error == null) {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("feedback", feedback);
                payload.put("grade", grade);
                payload.put("revision", revision);
                var result = client(request).mutate("PUT", ROOT + "/" + id + "/evaluation", payload);
                if (result.status() == 200) {
                    response.setStatus(HttpServletResponse.SC_SEE_OTHER);
                    response.setHeader("Location", request.getContextPath() + "/practices/view?id=" + id + "&entriesPage=" + entriesPage + "&saved=1");
                    return;
                }
                if (result.status() == 409) {
                    request.setAttribute("stale", true);
                    error = "Ocjena je izmijenjena u drugoj kartici. Vaš tekst je sačuvan; učitajte posljednju ocjenu prije nove izmjene.";
                } else if (result.status() == 400) error = "Ocjena nije sačuvana. Provjerite komentar i ocjenu.";
                else { status(request, response, result.status()); return; }
            }
            request.setAttribute("form", form);
            request.setAttribute("error", error);
            response.setStatus(Boolean.TRUE.equals(request.getAttribute("stale")) ? 409 : 400);
            show(request, response);
        } catch (IOException exception) { failure(request, response, exception); }
    }
}
