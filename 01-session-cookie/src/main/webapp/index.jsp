<%@ include file="/WEB-INF/jspf/header.jspf" %>
<%
    Integer visits = (Integer) session.getAttribute("visits");
    visits = visits == null ? 1 : visits + 1;
    session.setAttribute("visits", visits);
    @SuppressWarnings("unchecked")
    List<String> cart = (List<String>) session.getAttribute("cart");
%>
<h2>Home - server-side state lives in the HttpSession</h2>
<p>You do not need to be logged in to have a session. This page counts your visits and keeps a cart,
   both stored <b>on the server</b> in <code>HttpSession</code>. The browser only holds the
   <code>JSESSIONID</code> cookie, which is the key to find that state.</p>

<h3>Visit counter: <%= visits %></h3>
<p>Refresh the page: the counter grows. Delete the JSESSIONID cookie in DevTools and refresh: you get a new session and the counter restarts at 1.</p>

<h3>Cart</h3>
<ul>
<% if (cart == null || cart.isEmpty()) { %>
  <li><i>empty</i></li>
<% } else { for (String item : cart) { %>
  <li><%= Html.esc(item) %></li>
<% } } %>
</ul>
<form method="post" action="/cart">
  <input name="item" placeholder="item name">
  <button name="action" value="add">Add to cart</button>
  <button name="action" value="clear">Clear cart</button>
</form>
</body>
</html>
