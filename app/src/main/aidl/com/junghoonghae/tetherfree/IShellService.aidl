package com.junghoonghae.tetherfree;

interface IShellService {
    String runCommand(String command) = 1;
    String getSubscriptionsJson() = 2;
    void destroy() = 16777114;
}
