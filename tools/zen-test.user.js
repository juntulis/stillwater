// Settings of the separate test Zen, see zen-test.cmd. They are applied at every start.

// How the phone knows that this is the test account: see docs/PLANAS.md, stage 0.
user_pref("identity.fxaccounts.account.device.name", "Zen testas");

// Workspaces and their open tabs are synced only when both are on.
user_pref("services.sync.engine.spaces", true);
user_pref("zen.spaces-sync.normal-tabs", true);

// It must never offer to become the default browser.
user_pref("browser.shell.checkDefaultBrowser", false);
