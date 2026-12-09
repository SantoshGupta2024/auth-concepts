<%@ include file="/WEB-INF/jspf/header.jspf" %>
<h2 class="bad">403 Forbidden - request rejected by CsrfFilter</h2>
<p>Reason: <b><%= Html.esc(request.getAttribute("reason")) %></b></p>
<p>Your session cookie may well have arrived - the browser attaches it automatically. What was missing is proof
   that the request came from one of the bank's own pages.</p>
<p><a href="/">Back to the bank</a></p>
</body>
</html>
