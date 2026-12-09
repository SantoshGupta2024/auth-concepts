<%@ include file="/WEB-INF/jspf/header.jspf" %>
<%
    String user = (String) session.getAttribute("user");
%>
<h2>Welcome, <%= Html.esc(user) %></h2>
<div class="box">
  Balance: <b><%= Bank.BALANCES.get(user) %></b> &nbsp;|&nbsp; Email on file: <b><%= Html.esc(Bank.EMAILS.get(user)) %></b><br>
  All balances: <%= Html.esc(Bank.BALANCES) %>
</div>

<h3>Transfer money (POST)</h3>
<form method="post" action="/transfer">
  <input type="hidden" name="_csrf" value="<%= Html.esc(csrfToken) %>">
  To <select name="to"><option>bob</option><option>mallory</option><option>alice</option></select>
  Amount <input name="amount" value="10" size="6">
  <button>Transfer</button>
</form>

<h3>Change email (POST)</h3>
<form method="post" action="/change-email">
  <input type="hidden" name="_csrf" value="<%= Html.esc(csrfToken) %>">
  <input name="email" value="<%= Html.esc(Bank.EMAILS.get(user)) %>" size="30">
  <button>Change email</button>
</form>

<h3>Deliberately bad: state-changing GET</h3>
<p><a href="/transfer-get?to=bob&amount=5">/transfer-get?to=bob&amp;amount=5</a> - a plain link moves money.
   Neither the token filter nor the Origin check looks at GET requests, so this endpoint stays exploitable in every mode
   except where the cookie is not sent.</p>

<p class="box">Hidden field in the forms above: <code>_csrf=<%= Html.esc(csrfToken) %></code><br>
   It is always rendered, but only checked in SYNCHRONIZER_TOKEN and TOKEN_AND_ORIGIN modes.
   The attacker site cannot read this value: the same-origin policy stops it reading pages from http://localhost:8082.</p>

<%@ include file="/WEB-INF/jspf/events.jspf" %>
</body>
</html>
