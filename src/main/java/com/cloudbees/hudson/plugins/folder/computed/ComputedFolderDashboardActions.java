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

import edu.umd.cs.findbugs.annotations.NonNull;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import hudson.Extension;
import hudson.model.Action;
import hudson.model.Item;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import jenkins.model.TransientActionFactory;
import jenkins.model.experimentalflags.UserExperimentalFlag;
import jenkins.model.menu.Group;
import jenkins.model.menu.event.Event;
import jenkins.model.menu.event.LinkEvent;
import org.kohsuke.accmod.Restricted;
import org.kohsuke.accmod.restrictions.NoExternalUse;

/**
 * The actions of a {@link ComputedFolder} that its side panel offers, for the experimental dashboard of Jenkins,
 * which folders show instead of a side panel: recomputing it, such as scanning a multibranch project, and the log
 * and events of its computation.
 *
 * <p>The labels are worked out only when the actions are shown, as some folders, such as multibranch projects, look
 * up their actions to work out their own display name.
 */
@Extension
@Restricted(NoExternalUse.class)
public class ComputedFolderDashboardActions extends TransientActionFactory<ComputedFolder> {

    private static final String DASHBOARD_FLAG = "jenkins.model.experimentalflags.NewDashboardPageUserExperimentalFlag";

    @Override
    public Class<ComputedFolder> type() {
        return ComputedFolder.class;
    }

    @NonNull
    @Override
    @SuppressFBWarnings(
            value = "RCN_REDUNDANT_NULLCHECK_OF_NONNULL_VALUE",
            justification = "The computation is null while the folder is being constructed")
    public Collection<? extends Action> createFor(@NonNull ComputedFolder target) {
        // Without the dashboard, the side panel of the folder offers these actions.
        if (!Boolean.TRUE.equals(UserExperimentalFlag.getFlagValueForCurrentUser(DASHBOARD_FLAG))) {
            return List.of();
        }

        // Null while the folder is being constructed
        FolderComputation<?> computation = target.getComputation();
        if (computation == null) {
            return List.of();
        }

        // Relative to the folder, as the menus resolve each action against the URL of its owner
        String computationUrl = computation.getSearchUrl();
        List<Action> actions = new ArrayList<>();
        if (target.hasPermission(Item.BUILD) && target.isBuildable()) {
            actions.add(new ComputeNowAction(
                    () -> Messages.ComputedFolderDashboardActions_ComputeNow(computation.getDisplayName())));
        }
        actions.add(new LinkAction(
                () -> Messages.ComputedFolderDashboardActions_ComputeLog(computation.getDisplayName()),
                "symbol-terminal",
                computationUrl + "console"));
        if (target.isHasEvents()) {
            actions.add(new LinkAction(
                    () -> Messages.ComputedFolderDashboardActions_Events(target.getPronoun()),
                    "symbol-notifications",
                    computationUrl + "events"));
        }
        return actions;
    }

    private record ComputeNowAction(Supplier<String> displayName) implements Action {

        @Override
        public String getDisplayName() {
            return displayName.get();
        }

        @Override
        public String getIconFileName() {
            return "symbol-refresh";
        }

        @Override
        public String getUrlName() {
            return null;
        }

        @Override
        public Group getGroup() {
            return Group.IN_APP_BAR;
        }

        @Override
        public Event getEvent() {
            return LinkEvent.of("build?delay=0", LinkEvent.LinkEventType.POST);
        }
    }

    private record LinkAction(Supplier<String> displayName, String iconFileName, String urlName) implements Action {

        @Override
        public String getDisplayName() {
            return displayName.get();
        }

        @Override
        public String getIconFileName() {
            return iconFileName;
        }

        @Override
        public String getUrlName() {
            return urlName;
        }
    }
}
