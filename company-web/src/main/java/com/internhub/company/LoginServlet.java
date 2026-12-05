package com.internhub.company;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

@WebServlet("/login")
public class LoginServlet extends HttpServlet {
    private void show(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        response.setHeader("Cache-Control", "no-store");
        request.setAttribute("csrf", PortalSecurity.token(request.getSession()));
        request.getRequestDispatcher("/WEB-INF/views/login.jsp").forward(request, response);
    }
    @Override protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException { show(request, response); }
    @Override protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");
        HttpSession session = request.getSession(false);
        if (!PortalSecurity.valid(session, request.getParameter("csrf"))) { response.sendError(403); return; }
        BackendAuthClient previous = (BackendAuthClient) session.getAttribute(PortalSecurity.CLIENT);
        if (previous != null) {
            session.removeAttribute(PortalSecurity.CLIENT);
            try { previous.logout(); }
            catch (IOException ex) { session.invalidate(); response.sendError(503, "Prijava je privremeno nedostupna. Pokušajte ponovo."); return; }
        }
        String username = request.getParameter("username");
        String password = request.getParameter("password");
        if (username == null || username.isBlank() || username.length() > 100 || password == null || password.isEmpty() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            response.setStatus(400); request.setAttribute("error", "Unesite ispravno korisničko ime i lozinku.");
            if (username != null && username.length() <= 100) request.setAttribute("username", username);
            show(request, response); return;
        }
        try {
            BackendAuthClient client = BackendAuthClient.create();
            if (!client.login(username, password)) {
                response.setStatus(401); request.setAttribute("error", "Neispravno korisničko ime ili lozinka."); request.setAttribute("username", username); show(request, response); return;
            }
            request.changeSessionId();
            session.setAttribute(PortalSecurity.CLIENT, client);
            session.removeAttribute(PortalSecurity.CSRF);
            response.sendRedirect(request.getContextPath() + "/home");
        } catch (IOException ex) { response.sendError(503, "Prijava je privremeno nedostupna. Pokušajte ponovo."); }
    }
}
