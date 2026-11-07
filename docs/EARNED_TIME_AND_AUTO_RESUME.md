# Earned Time and Auto-Resume

Two features that sit on top of the basic limits (see [ARCHITECTURE.md](ARCHITECTURE.md)).

## 1. Earned time

From the dashboard, open **Earn Time**, choose an app that earns time, set a rate of 1-100%, choose the apps that share the balance, switch the mode on and tap **Save**.

Example: studying for 25 minutes at a 20% rate earns 5 minutes that Facebook and the other chosen apps can spend together. When the balance runs out, the apps in the group are blocked, and the block screen offers to open the earning app. Exceptions: an app with its own limit that is switched on goes back to that limit, and an app whose own limit is switched off is used freely.

### Rate mode

* Only foreground time after the mode is switched on counts; nothing is added while the screen is off.
* The balance is stored and is not reset daily. Changing the rate only affects time earned afterwards.
* While there is a balance, the apps in the group ignore their day, session and hour schedules, and the earning app is exempt from those schedules while the mode is on.
* Switching the mode off keeps the balance and goes back to the previous schedules, if any.
* It needs Usage Access and Display over other apps, like the limit mode.
* If the service is interrupted for more than 24 hours, the stored balance is kept but the uncertain stretch of history is ignored.

### Milestone mode

Choose **Milestone** instead of **By rate %**: for example, every 25 minutes in the earning app grants 5 minutes of leisure time. Until a milestone is reached no minutes are granted; several milestones in one go grant several rewards. The remaining progress is kept across study sessions and restarts. Changing the earning app, the reward type or the milestone settings resets the progress and keeps the balance already earned.

## 2. Auto-resume of a limit switch

In an app's configuration, switch on **Auto re-enable limit**, enter a wait of 1-1440 minutes and save.

* When that app's switch is turned off on the dashboard, the app stores the time at which it will be turned back on, and the dashboard shows that time.
* When it is due, the monitoring service switches it back on, even if every switch is off.
* Switching it on by hand cancels the pending appointment.
* Earlier usage still counts; the quota is not reset.
* The appointment is stored in the database. If it is already overdue, the service handles it as soon as the screen turns on or the service restarts.
* Deleting the app's configuration deletes the appointment.
* This applies to each app's limit switch. It is not a restart of the Android app.
