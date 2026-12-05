<%@ taglib prefix="display" uri="urn:internhub:display" %>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html>
<html lang="sr-Latn"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Prakse | InternHub</title><link rel="stylesheet" href="<c:url value='/assets/styles.css'/>"></head>
<body><%@ include file="header.jspf" %><main class="tracking-workspace">
  <h1>Prakse</h1>
  <p>Pregled dnevnika i ocjena za prihvaćene prijave.</p>
  <c:choose>
    <c:when test="${empty listing.items}"><p>Na ovoj stranici nema prihvaćenih praksi.</p></c:when>
    <c:otherwise>
      <p class="scroll-hint">Pomjerite tabelu vodoravno za ostale kolone i dnevnik.</p>
      <div class="table-scroll tracking-table-scroll" tabindex="0" role="region" aria-label="Prihvaćene prakse">
        <table class="tracking-table"><thead><tr><th scope="col">Student</th><th scope="col">Praksa</th><th scope="col">Kompanija</th><th scope="col">Period</th><th scope="col">Dnevnik</th></tr></thead>
        <tbody><c:forEach items="${listing.items}" var="item">
          <tr><td><c:out value="${item.studentFirstName}"/> <c:out value="${item.studentLastName}"/><span class="tracking-secondary"><c:out value="${item.indexNumber}"/></span></td>
            <td><c:out value="${item.title}"/></td><td><c:out value="${item.companyName}"/></td><td><c:out value="${display:date(item.startDate)}"/> – <c:out value="${display:date(item.endDate)}"/></td>
            <td><c:url var="diary" value="/practices/view"><c:param name="id" value="${item.applicationId}"/></c:url><a href="<c:out value='${diary}'/>">Pregled dnevnika</a></td></tr>
        </c:forEach></tbody></table>
      </div>
    </c:otherwise>
  </c:choose>
  <nav class="pagination" aria-label="Stranice praksi">
    <c:if test="${listing.page gt 0}"><c:url var="previous" value="/practices"><c:param name="page" value="${listing.page - 1}"/></c:url><a href="<c:out value='${previous}'/>">Prethodna</a></c:if>
    <span>Stranica <c:out value="${listing.page + 1}"/> od <c:out value="${listing.totalPages gt 0 ? listing.totalPages : 1}"/></span>
    <c:if test="${listing.page + 1 lt listing.totalPages}"><c:url var="next" value="/practices"><c:param name="page" value="${listing.page + 1}"/></c:url><a href="<c:out value='${next}'/>">Sljedeća</a></c:if>
  </nav>
</main></body></html>
