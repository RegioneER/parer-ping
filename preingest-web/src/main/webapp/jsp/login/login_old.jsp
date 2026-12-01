<%--
 Engineering Ingegneria Informatica S.p.A.

 Copyright (C) 2023 Regione Emilia-Romagna
 <p/>
 This program is free software: you can redistribute it and/or modify it under the terms of
 the GNU Affero General Public License as published by the Free Software Foundation,
 either version 3 of the License, or (at your option) any later version.
 <p/>
 This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 See the GNU Affero General Public License for more details.
 <p/>
 You should have received a copy of the GNU Affero General Public License along with this program.
 If not, see <https://www.gnu.org/licenses/>.
 --%>

<%@page import="it.eng.spagoCore.ConfigSingleton"%>
<%@ include file="../../include.jsp"%>

<sl:html>
    <sl:head title="Autenticazione - Sacer" />
    <sl:body>
        <sl:header description="Autenticazione - Sacer" showHomeBtn="false"/>
        <sl:newLine skipLine="true"/>
        <div class="logo"><img src="<c:url value="/img/sacer_ultimate.jpg" />" alt="Sacer" class="logoImg" /></div>

        
        <div id="content">
            <slf:messageBox />
            <sl:newLine skipLine="true"/>
            <form  method="post" action="<c:url value="./Login.html"/>" autocomplete="off" >


                <div id="contenuto">

                    <br />
                    <div class="w60 modulo">
                        <fieldset>
                            <legend>Autenticazione</legend>
                            <div class="containerLeft w50">

                                <div class="newLine skipLine"></div>
                                I campi sono tutti obbligatori<br />
                                <br />

                                <div>
                                    <input name="operation" type="hidden" id="operation" value="passIn"/>

                                    <!--username-->
                                    <label class="slLabel w40" for="txtUsername">Username:&nbsp;</label>
                                    <input name="username" class="slText w40" type="text" accesskey="U" id="txtUsername" autocomplete="username"/>

                                    <div class="newLine skipLine"></div>
                                    <!-- vecchia password-->
                                    <label class="slLabel w40" for="txtOldPassword" accesskey="P" >Password:&nbsp;</label>
                                    <input name="password" class="slText w40" type="password" id="txtOldPassword" autocomplete="current-password"/>

                                    <div class="newLine skipLine"></div>

                                    <div class="pulsantiera">

                                        <input type="submit" name="Login" value="Accedi" accesskey="A" /><br />
                                        <br />
                                    </div>
                                </div>
                            </div>
                        </fieldset>

                    </div>
                </div>                    

            </form>
        </div>
        <!--Footer-->
        <sl:footer />
    </sl:body>
</sl:html>
