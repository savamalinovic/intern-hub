package com.internhub.company;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@WebServlet("/password")
public class PasswordServlet extends HttpServlet {
    private void show(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        request.getRequestDispatcher("/WEB-INF/views/password.jsp").forward(request, response);
    }
    @Override protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        show(request, response);
    }
    private boolean valid(String value) {
        return value != null && !value.isEmpty() && value.length() <= 128
                && value.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
    @Override protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");
        if (!PortalSecurity.valid(request.getSession(false), request.getParameter("csrf"))) { response.sendError(403); return; }
        String currentPassword = request.getParameter("currentPassword");
        String newPassword = request.getParameter("newPassword");
        String confirmation = request.getParameter("confirmPassword");
        if (!valid(currentPassword) || !valid(newPassword) || !valid(confirmation)
                || newPassword.isBlank() || !newPassword.equals(confirmation) || newPassword.equals(currentPassword)) {
            response.setStatus(400);
            request.setAttribute("error", "Unesite trenutnu i različitu novu lozinku dozvoljene dužine. Nove lozinke moraju biti jednake.");
            show(request, response); return;
        }
        BackendAuthClient client = (BackendAuthClient) request.getSession(false).getAttribute(PortalSecurity.CLIENT);
        try {
            var result = client.mutate("POST", "/api/company/password", Map.of("currentPassword", currentPassword, "newPassword", newPassword));
            if (result.status() == 204) {
                request.getSession().invalidate();
                response.setStatus(HttpServletResponse.SC_SEE_OTHER);
                response.setHeader("Location", request.getContextPath() + "/login?passwordChanged=1");
                return;
            }
            if (result.status() == 401) {
                request.getSession().invalidate(); response.sendRedirect(request.getContextPath() + "/login"); return;
            }
            if (result.status() == 403) { response.sendError(403); return; }
            if (result.status() == 400 || result.status() == 409) {
                response.setStatus(result.status());
                request.setAttribute("error", "Lozinka nije promijenjena. Provjerite trenutnu lozinku i unesite različitu novu lozinku.");
                show(request, response); return;
            }
            response.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo.");
        } catch (IOException exception) {
            if (exception instanceof BackendAuthClient.BackendException backend && backend.status == 401) {
                request.getSession().invalidate(); response.sendRedirect(request.getContextPath() + "/login"); return;
            }
            response.sendError(503, "Portal je privremeno nedostupan. Pokušajte ponovo.");
        }
    }
}
