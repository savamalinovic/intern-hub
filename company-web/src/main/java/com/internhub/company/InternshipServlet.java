package com.internhub.company;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

@WebServlet(urlPatterns = {"/internships", "/internships/new", "/internships/view", "/internships/edit", "/internships/delete"})
public class InternshipServlet extends HttpServlet {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private int pageSize, technologyLimit;
    @Override public void init() throws ServletException {
        Properties p = new Properties();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            if (in == null) throw new IOException("Missing configuration");
            p.load(in);
            pageSize = Integer.parseInt(p.getProperty("internships.page-size", "10").trim());
            technologyLimit = Integer.parseInt(p.getProperty("internships.max-technologies", "20").trim());
            if (pageSize < 1 || pageSize > 50 || technologyLimit < 1 || technologyLimit > 20) throw new IllegalArgumentException();
        } catch (IOException | IllegalArgumentException ex) { throw new ServletException("Invalid internship configuration", ex); }
    }
    private BackendAuthClient client(HttpServletRequest req) { return (BackendAuthClient) req.getSession(false).getAttribute(PortalSecurity.CLIENT); }
    private boolean handle(HttpServletRequest req, HttpServletResponse resp, int status) throws IOException {
        if (status == 401) { req.getSession().invalidate(); resp.sendRedirect(req.getContextPath() + "/login"); return false; }
        if (status == 403 || status == 404) { resp.sendError(status); return false; }
        if (status >= 500) { resp.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo."); return false; }
        return true;
    }
    private void failure(HttpServletRequest req, HttpServletResponse resp, IOException ex) throws IOException {
        if (ex instanceof BackendAuthClient.BackendException b && !handle(req, resp, b.status)) return;
        resp.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo.");
    }
    private Long id(HttpServletRequest req) {
        try { long id = Long.parseLong(req.getParameter("id")); return id > 0 ? id : null; }
        catch (RuntimeException ex) { return null; }
    }
    private void view(HttpServletRequest req, HttpServletResponse resp, String name) throws ServletException, IOException {
        req.setAttribute("technologyLimit", technologyLimit);
        req.getRequestDispatcher("/WEB-INF/views/" + name + ".jsp").forward(req, resp);
    }
    private Map<?, ?> map(com.fasterxml.jackson.databind.JsonNode node) { return MAPPER.convertValue(node, Map.class); }
    @Override protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String path = req.getServletPath();
        if (path.equals("/internships/delete")) { resp.sendError(405); return; }
        try {
            if (path.equals("/internships/new")) { req.setAttribute("form", Map.of("status", "DRAFT")); view(req, resp, "internship-form"); return; }
            if (path.equals("/internships")) {
                int page;
                try { page = req.getParameter("page") == null ? 0 : Integer.parseInt(req.getParameter("page")); if (page < 0) throw new NumberFormatException(); }
                catch (NumberFormatException ex) { resp.sendError(400); return; }
                var result = client(req).get("/api/company/internships?page=" + page + "&size=" + pageSize);
                if (!handle(req, resp, result.status())) return;
                if (result.status() != 200 || result.body() == null) { resp.sendError(503); return; }
                req.setAttribute("listing", map(result.body()));
                Object flash = req.getSession().getAttribute("internshipFlash"); req.getSession().removeAttribute("internshipFlash"); req.setAttribute("flash", flash);
                view(req, resp, "internships"); return;
            }
            Long id = id(req); if (id == null) { resp.sendError(400); return; }
            var result = client(req).get("/api/company/internships/" + id);
            if (!handle(req, resp, result.status())) return;
            if (result.status() != 200 || result.body() == null) { resp.sendError(503); return; }
            Map<?, ?> data = map(result.body());
            if (path.equals("/internships/edit")) {
                Map<String, Object> form = new HashMap<>(); data.forEach((k,v) -> form.put(k.toString(), v));
                Object technologies = form.get("technologies"); if (technologies instanceof List<?> list) form.put("technologies", String.join(", ", list.stream().map(Object::toString).toList()));
                req.setAttribute("form", form); req.setAttribute("editing", true); view(req, resp, "internship-form");
            } else { req.setAttribute("internship", data); view(req, resp, "internship-detail"); }
        } catch (IOException ex) { failure(req, resp, ex); }
    }
    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.setCharacterEncoding("UTF-8");
        if (!PortalSecurity.valid(req.getSession(false), req.getParameter("csrf"))) { resp.sendError(403); return; }
        String path = req.getServletPath(); boolean editing = path.equals("/internships/edit");
        if (!editing && !path.equals("/internships/new") && !path.equals("/internships/delete")) { resp.sendError(405); return; }
        Long id = path.equals("/internships/new") ? null : id(req);
        if (!path.equals("/internships/new") && id == null) { resp.sendError(400); return; }
        try {
            if (path.equals("/internships/delete")) {
                if (!"yes".equals(req.getParameter("confirm"))) { resp.sendRedirect(req.getContextPath() + "/internships/view?id=" + id + "&confirmation=required"); return; }
                var result = client(req).mutate("DELETE", "/api/company/internships/" + id, null);
                if (!handle(req, resp, result.status())) return;
                if (result.status() == 409) { resp.sendRedirect(req.getContextPath() + "/internships/view?id=" + id + "&referenced=yes"); return; }
                if (result.status() != 204) { resp.sendError(503); return; }
                req.getSession().setAttribute("internshipFlash", "Praksa je obrisana."); resp.sendRedirect(req.getContextPath() + "/internships"); return;
            }
            Map<String, Object> form = new LinkedHashMap<>();
            for (String field : List.of("title", "description", "requirements", "startDate", "endDate", "status", "technologies", "revision")) form.put(field, Optional.ofNullable(req.getParameter(field)).orElse(""));
            if (editing) form.put("id", id);
            String error = validate(form, editing);
            if (error == null) {
                Map<String, Object> payload = new LinkedHashMap<>(form); payload.remove("id");
                payload.put("technologies", Arrays.stream(((String) form.get("technologies")).split(",", -1)).map(String::trim).toList());
                if (editing) payload.put("revision", Integer.parseInt((String) form.get("revision"))); else payload.remove("revision");
                var result = client(req).mutate(editing ? "PUT" : "POST", "/api/company/internships" + (editing ? "/" + id : ""), payload);
                if (!handle(req, resp, result.status())) return;
                if (result.status() == (editing ? 200 : 201)) { req.getSession().setAttribute("internshipFlash", editing ? "Praksa je izmijenjena." : "Praksa je dodata."); resp.sendRedirect(req.getContextPath() + "/internships"); return; }
                if (result.status() == 409 && editing) { req.setAttribute("stale", true); error = "Praksa je izmijenjena. Učitajte posljednju verziju prije nove izmjene."; }
                else if (result.status() == 400 || result.status() == 409) error = "Praksa nije sačuvana. Provjerite polja i pokušajte ponovo.";
                else { resp.sendError(503); return; }
            }
            resp.setStatus(Boolean.TRUE.equals(req.getAttribute("stale")) ? 409 : 400); req.setAttribute("error", error); req.setAttribute("editing", editing); req.setAttribute("form", form); view(req, resp, "internship-form");
        } catch (IOException ex) { failure(req, resp, ex); }
    }
    private String validate(Map<String, Object> f, boolean editing) {
        String title = ((String) f.get("title")).trim(), description = ((String) f.get("description")).trim(), requirements = (String) f.get("requirements");
        if (title.isEmpty() || title.length() > 200 || description.isEmpty() || description.length() > 10000 || requirements.length() > 10000) return "Unesite naziv i opis u okviru navedenih ograničenja.";
        if (!List.of("DRAFT", "PUBLISHED", "CLOSED", "ARCHIVED").contains(f.get("status"))) return "Izaberite ispravan status.";
        try { LocalDate start = LocalDate.parse((String) f.get("startDate")), end = LocalDate.parse((String) f.get("endDate")); if (start.getYear() < 1 || start.getYear() > 9999 || end.getYear() < 1 || end.getYear() > 9999) return "Unesite datume sa godinama između 0001. i 9999."; if (end.isBefore(start)) return "Datum završetka ne može biti prije datuma početka."; }
        catch (DateTimeParseException ex) { return "Unesite ispravne datume početka i završetka."; }
        String[] names = ((String) f.get("technologies")).split(",", -1);
        if (names.length > technologyLimit || Arrays.stream(names).anyMatch(n -> n.trim().isEmpty() || n.trim().length() > 100)) return "Unesite od 1 do " + technologyLimit + " naziva tehnologija, najviše 100 znakova po nazivu.";
        if (editing) try { if (Integer.parseInt((String) f.get("revision")) < 1) throw new NumberFormatException(); } catch (NumberFormatException ex) { return "Neispravna verzija. Ponovo učitajte praksu."; }
        f.put("title", title); f.put("description", description); return null;
    }
}
