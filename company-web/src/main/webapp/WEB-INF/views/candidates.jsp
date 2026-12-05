<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html>
<html lang="sr-Latn">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Prijavljeni studenti | InternHub</title>
  <link rel="stylesheet" href="<c:url value='/assets/styles.css'/>">
</head>
<body>
<%@ include file="header.jspf" %>
<main>
  <c:url var="back" value="/internships/view"><c:param name="id" value="${internshipId}"/></c:url>
  <p><a href="<c:out value='${back}'/>">Nazad na praksu</a></p>
  <h1>Prijavljeni studenti</h1>
  <p class="hint">Odluke o prihvatanju i odbijanju su konačne.</p>
  <c:if test="${not empty decisionMessage}">
    <c:choose>
      <c:when test="${decisionConflict}"><p role="alert"><c:out value="${decisionMessage}"/></p></c:when>
      <c:otherwise><p class="notice" role="status"><c:out value="${decisionMessage}"/></p></c:otherwise>
    </c:choose>
  </c:if>
  <c:choose>
    <c:when test="${empty listing.items}"><p>Na ovoj stranici nema prijavljenih studenata.</p></c:when>
    <c:otherwise>
      <div class="table-scroll" tabindex="0" role="region" aria-label="Prijavljeni studenti i odluke">
        <table class="candidate-table">
          <thead><tr><th scope="col">Student</th><th scope="col">Status</th><th scope="col">CV</th><th scope="col">Odluka</th></tr></thead>
          <tbody>
          <c:forEach items="${listing.items}" var="item">
            <tr>
              <td class="candidate-name"><c:out value="${item.firstName}"/> <c:out value="${item.lastName}"/></td>
              <td><c:out value="${labels[item.status]}"/></td>
              <td>
                <c:choose>
                  <c:when test="${item.hasCv}">
                    <c:url var="cvUrl" value="/candidates/cv"><c:param name="applicationId" value="${item.applicationId}"/></c:url>
                    <a href="<c:out value='${cvUrl}'/>">Pregled CV-a</a>
                  </c:when>
                  <c:otherwise>Nije dostupno</c:otherwise>
                </c:choose>
              </td>
              <td>
                <c:choose>
                  <c:when test="${item.status eq 'PENDING'}">
                    <form class="candidate-decision" method="post" action="<c:url value='/candidates/decision'/>">
                      <input type="hidden" name="csrf" value="<c:out value='${csrf}'/>">
                      <input type="hidden" name="applicationId" value="<c:out value='${item.applicationId}'/>">
                      <input type="hidden" name="internshipId" value="<c:out value='${internshipId}'/>">
                      <input type="hidden" name="page" value="<c:out value='${listing.page}'/>">
                      <button type="submit" name="status" value="ACCEPTED" aria-label="Prihvati <c:out value='${item.firstName}'/> <c:out value='${item.lastName}'/>">Prihvati</button>
                      <button class="secondary" type="submit" name="status" value="REJECTED" aria-label="Odbij <c:out value='${item.firstName}'/> <c:out value='${item.lastName}'/>">Odbij</button>
                    </form>
                  </c:when>
                  <c:otherwise><span class="hint">Odluka je sačuvana</span></c:otherwise>
                </c:choose>
              </td>
            </tr>
          </c:forEach>
          </tbody>
        </table>
      </div>
    </c:otherwise>
  </c:choose>
  <nav class="pagination" aria-label="Stranice prijavljenih studenata">
    <c:if test="${listing.page gt 0}">
      <c:url var="previous" value="/candidates"><c:param name="internshipId" value="${internshipId}"/><c:param name="page" value="${listing.page - 1}"/></c:url>
      <a href="<c:out value='${previous}'/>">Prethodna</a>
    </c:if>
    <span>Stranica <c:out value="${listing.page + 1}"/> od <c:out value="${listing.totalPages gt 0 ? listing.totalPages : 1}"/></span>
    <c:if test="${listing.page + 1 lt listing.totalPages}">
      <c:url var="next" value="/candidates"><c:param name="internshipId" value="${internshipId}"/><c:param name="page" value="${listing.page + 1}"/></c:url>
      <a href="<c:out value='${next}'/>">Sljedeća</a>
    </c:if>
  </nav>
</main>
</body>
</html>
