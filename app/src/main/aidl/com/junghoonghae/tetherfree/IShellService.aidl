package com.junghoonghae.tetherfree;

interface IShellService {
    String runCommand(String command) = 1;
    void destroy() = 16777114;
}
