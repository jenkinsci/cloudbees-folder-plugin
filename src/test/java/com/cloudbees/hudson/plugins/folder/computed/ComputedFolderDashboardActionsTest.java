/*
 * The MIT License
 *
 * Copyright 2026 Tim Jacomb
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */

package com.cloudbees.hudson.plugins.folder.computed;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;

import com.cloudbees.hudson.plugins.folder.AbstractFolderDescriptor;
import hudson.model.Action;
import hudson.model.FreeStyleProject;
import hudson.model.Item;
import hudson.model.ItemGroup;
import hudson.model.TaskListener;
import hudson.model.TopLevelItem;
import hudson.model.User;
import hudson.security.ACL;
import hudson.security.ACLContext;
import hudson.util.StreamTaskListener;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;
import jenkins.model.Jenkins;
import jenkins.model.experimentalflags.UserExperimentalFlagsProperty;
import jenkins.model.menu.Group;
import jenkins.model.menu.event.LinkEvent;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.MockAuthorizationStrategy;
import org.jvnet.hudson.test.TestExtension;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class ComputedFolderDashboardActionsTest {

    private JenkinsRule j;

    @BeforeEach
    void setUp(JenkinsRule rule) throws Exception {
        j = rule;
        j.jenkins.setSecurityRealm(j.createDummySecurityRealm());
        j.jenkins.setAuthorizationStrategy(new MockAuthorizationStrategy()
                .grant(Jenkins.ADMINISTER)
                .everywhere()
                .to("alice")
                .grant(Jenkins.READ, Item.READ)
                .everywhere()
                .to("bob"));
        dashboard("alice", true);
        dashboard("bob", true);
    }

    @Test
    void dashboardOffersTheActionsOfTheSidePanel() throws Exception {
        SimpleComputedFolder folder = j.jenkins.createProject(SimpleComputedFolder.class, "folder");

        Map<String, Action> actions = actionsFor(folder, "alice");

        assertThat(actions.keySet(), contains("Folder Computation Now", "Folder Computation Log"));
        Action computeNow = actions.get("Folder Computation Now");
        assertThat(computeNow.getGroup(), is(Group.IN_APP_BAR));
        LinkEvent event = (LinkEvent) computeNow.getEvent();
        assertThat(event.getUrl(), is("build?delay=0"));
        assertThat(event.getType(), is(LinkEvent.LinkEventType.POST));
        assertThat(actions.get("Folder Computation Log").getUrlName(), is("computation/console"));
    }

    @Test
    void dashboardOffersEventsOnlyWhenThereAreSome() throws Exception {
        SimpleComputedFolder folder = j.jenkins.createProject(SimpleComputedFolder.class, "folder");
        try (StreamTaskListener listener = folder.getComputation().createEventsListener()) {
            listener.getLogger().println("an event");
        }

        Map<String, Action> actions = actionsFor(folder, "alice");

        assertThat(actions.get("Folder Events").getUrlName(), is("computation/events"));
    }

    @Test
    void recomputingNeedsBuildPermission() throws Exception {
        SimpleComputedFolder folder = j.jenkins.createProject(SimpleComputedFolder.class, "folder");

        assertThat(actionsFor(folder, "bob").keySet(), contains("Folder Computation Log"));
    }

    @Test
    void noActionsWithoutTheDashboard() throws Exception {
        dashboard("alice", false);
        SimpleComputedFolder folder = j.jenkins.createProject(SimpleComputedFolder.class, "folder");

        assertThat(actionsFor(folder, "alice").keySet(), empty());
    }

    @Test
    void folderMenuLinksToTheComputation() throws Exception {
        j.jenkins.createProject(SimpleComputedFolder.class, "folder");

        try (JenkinsRule.WebClient wc = j.createWebClient().login("alice")) {
            JSONArray items = JSONObject.fromObject(wc.goTo("job/folder/contextMenu", "application/json")
                            .getWebResponse()
                            .getContentAsString())
                    .getJSONArray("items");
            Map<String, JSONObject> menu = new LinkedHashMap<>();
            for (Object item : items) {
                menu.put(((JSONObject) item).optString("displayName"), (JSONObject) item);
            }

            JSONObject log = menu.get("Folder Computation Log");
            assertThat(log.getString("baseUrl"), is(j.contextPath + "/job/folder/"));
            assertThat(log.getJSONObject("event").getString("url"), is("computation/console"));
            JSONObject computeNow = menu.get("Folder Computation Now");
            assertThat(computeNow.getString("baseUrl"), is(j.contextPath + "/job/folder/"));
            assertThat(computeNow.getJSONObject("event").getString("url"), is("build?delay=0"));

            // The link, resolved against the folder as the menu does, opens the log
            URL url = new URL(
                    j.getURL(),
                    log.getString("baseUrl") + log.getJSONObject("event").getString("url"));
            assertThat(wc.getPage(url).getWebResponse().getStatusCode(), is(200));
        }
    }

    private static void dashboard(String user, boolean enabled) throws Exception {
        User.getById(user, true)
                .addProperty(new UserExperimentalFlagsProperty(
                        Map.of("new-dashboard-page.flag", Boolean.toString(enabled))));
    }

    private static Map<String, Action> actionsFor(SimpleComputedFolder folder, String user) {
        Map<String, Action> result = new LinkedHashMap<>();
        try (ACLContext ignored = ACL.as(User.getById(user, false))) {
            for (Action action : new ComputedFolderDashboardActions().createFor(folder)) {
                result.put(action.getDisplayName(), action);
            }
        }
        return result;
    }

    public static final class SimpleComputedFolder extends ComputedFolder<FreeStyleProject> {

        public SimpleComputedFolder(ItemGroup parent, String name) {
            super(parent, name);
        }

        @Override
        protected void computeChildren(ChildObserver<FreeStyleProject> observer, TaskListener listener) {}

        @TestExtension
        public static final class DescriptorImpl extends AbstractFolderDescriptor {

            @Override
            public TopLevelItem newInstance(ItemGroup parent, String name) {
                return new SimpleComputedFolder(parent, name);
            }
        }
    }
}
