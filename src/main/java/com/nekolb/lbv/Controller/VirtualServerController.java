package com.nekolb.lbv.Controller;

import com.nekolb.lbv.Proxy.LbAlgorithm;
import com.nekolb.lbv.Model.VirtualServer;
import com.nekolb.lbv.Service.VirtualServerService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.List;

@Controller
@RequestMapping("/vservers")
public class VirtualServerController {

    @Autowired
    private VirtualServerService virtualServerService;

    // =========================================================================
    // GET /vservers — Dashboard
    // =========================================================================

    @GetMapping
    public String dashboard(Model model) {
        model.addAttribute("vservers", virtualServerService.getAllVirtualServers());
        model.addAttribute("runningStatus", virtualServerService.getAllRunningStatus());
        model.addAttribute("activeConns", virtualServerService.getActiveConnectionCounts());
        return "dashboard";
    }

    // =========================================================================
    // GET /vservers/new — Blank create form
    // =========================================================================

    @GetMapping("/new")
    public String newForm(Model model) {
        VirtualServer vs = new VirtualServer();
        vs.setLbAlgorithm(LbAlgorithm.ROUND_ROBIN);
        model.addAttribute("vs", vs);
        model.addAttribute("algorithms", LbAlgorithm.values());
        return "vserver-form";
    }

    // =========================================================================
    // POST /vservers/create — Save new vserver
    // =========================================================================

    @PostMapping("/create")
    public String create(
            @RequestParam String virtualServerName,
            @RequestParam String virtualServerIP,
            @RequestParam Integer port,
            @RequestParam LbAlgorithm lbAlgorithm,
            @RequestParam(value = "virtualServerServices", required = false) List<String> services,
            RedirectAttributes redirectAttrs) {

        try {
            // Save base vserver first
            virtualServerService.addVirtualServer(virtualServerName, virtualServerIP, port);

            // Get the saved vserver to get its generated ID
            VirtualServer saved = virtualServerService.getAllVirtualServers()
                    .stream()
                    .filter(v -> v.getVirtualServerName().equals(virtualServerName))
                    .findFirst()
                    .orElseThrow();

            // Update algorithm (addVirtualServer defaults to ROUND_ROBIN)
            virtualServerService.updateVirtualServer(
                    saved.getId(), virtualServerName, virtualServerIP, port, lbAlgorithm);

            // Bind each backend service
            if (services != null) {
                for (String svc : services) {
                    if (svc != null && !svc.isBlank()) {
                        virtualServerService.bindService(saved.getId(), svc.trim());
                    }
                }
            }

            redirectAttrs.addFlashAttribute("successMsg",
                    "VServer '" + virtualServerName + "' created successfully.");

        } catch (Exception e) {
            redirectAttrs.addFlashAttribute("errorMsg", "Failed to create: " + e.getMessage());
        }

        return "redirect:/vservers";
    }

    // =========================================================================
    // GET /vservers/{id}/edit — Pre-filled edit form
    // =========================================================================

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Integer id, Model model, RedirectAttributes redirectAttrs) {
        try {
            VirtualServer vs = virtualServerService.getVirtualServerById(id);
            model.addAttribute("vs", vs);
            model.addAttribute("algorithms", LbAlgorithm.values());
            return "vserver-form";
        } catch (Exception e) {
            redirectAttrs.addFlashAttribute("errorMsg", "VServer not found: " + id);
            return "redirect:/vservers";
        }
    }

    // =========================================================================
    // POST /vservers/{id}/update — Save edits
    // =========================================================================

    @PostMapping("/{id}/update")
    public String update(
            @PathVariable Integer id,
            @RequestParam String virtualServerName,
            @RequestParam String virtualServerIP,
            @RequestParam Integer port,
            @RequestParam LbAlgorithm lbAlgorithm,
            @RequestParam(value = "virtualServerServices", required = false) List<String> services,
            RedirectAttributes redirectAttrs) {

        try {
            // Update core fields (also stops proxy if running)
            virtualServerService.updateVirtualServer(id, virtualServerName, virtualServerIP, port, lbAlgorithm);

            // Replace all services — clear existing then re-bind
            VirtualServer vs = virtualServerService.getVirtualServerById(id);
            List<String> existing = vs.getVirtualServerServices();

            // Unbind all current services
            if (existing != null) {
                for (String svc : List.copyOf(existing)) {
                    virtualServerService.unbindService(id, svc);
                }
            }

            // Bind the new list
            if (services != null) {
                for (String svc : services) {
                    if (svc != null && !svc.isBlank()) {
                        virtualServerService.bindService(id, svc.trim());
                    }
                }
            }

            redirectAttrs.addFlashAttribute("successMsg",
                    "VServer '" + virtualServerName + "' updated. Restart to apply changes.");

        } catch (Exception e) {
            redirectAttrs.addFlashAttribute("errorMsg", "Failed to update: " + e.getMessage());
        }

        return "redirect:/vservers";
    }

    // =========================================================================
    // POST /vservers/{id}/start — Start proxy listener
    // =========================================================================

    @PostMapping("/{id}/start")
    public String start(@PathVariable Integer id, RedirectAttributes redirectAttrs) {
        try {
            virtualServerService.startVirtualServer(id);
            VirtualServer vs = virtualServerService.getVirtualServerById(id);
            redirectAttrs.addFlashAttribute("successMsg",
                    "VServer '" + vs.getVirtualServerName() + "' started on "
                            + vs.getVirtualServerIP() + ":" + vs.getPort());
        } catch (IOException e) {
            redirectAttrs.addFlashAttribute("errorMsg", "Failed to start: " + e.getMessage());
        } catch (IllegalStateException e) {
            redirectAttrs.addFlashAttribute("errorMsg", e.getMessage());
        }
        return "redirect:/vservers";
    }

    // =========================================================================
    // POST /vservers/{id}/stop — Stop proxy listener
    // =========================================================================

    @PostMapping("/{id}/stop")
    public String stop(@PathVariable Integer id, RedirectAttributes redirectAttrs) {
        try {
            VirtualServer vs = virtualServerService.getVirtualServerById(id);
            virtualServerService.stopVirtualServer(id);
            redirectAttrs.addFlashAttribute("successMsg",
                    "VServer '" + vs.getVirtualServerName() + "' stopped.");
        } catch (Exception e) {
            redirectAttrs.addFlashAttribute("errorMsg", "Failed to stop: " + e.getMessage());
        }
        return "redirect:/vservers";
    }

    // =========================================================================
    // POST /vservers/{id}/restart — Restart proxy listener
    // =========================================================================

    @PostMapping("/{id}/restart")
    public String restart(@PathVariable Integer id, RedirectAttributes redirectAttrs) {
        try {
            VirtualServer vs = virtualServerService.getVirtualServerById(id);
            virtualServerService.restartVirtualServer(id);
            redirectAttrs.addFlashAttribute("successMsg",
                    "VServer '" + vs.getVirtualServerName() + "' restarted.");
        } catch (Exception e) {
            redirectAttrs.addFlashAttribute("errorMsg", "Failed to restart: " + e.getMessage());
        }
        return "redirect:/vservers";
    }

    // =========================================================================
    // POST /vservers/{id}/bind — Bind a single backend service
    // =========================================================================

    @PostMapping("/{id}/bind")
    public String bind(
            @PathVariable Integer id,
            @RequestParam String serviceAddress,
            RedirectAttributes redirectAttrs) {

        try {
            virtualServerService.bindService(id, serviceAddress.trim());
            redirectAttrs.addFlashAttribute("successMsg",
                    "Backend '" + serviceAddress + "' bound successfully.");
        } catch (Exception e) {
            redirectAttrs.addFlashAttribute("errorMsg", "Failed to bind: " + e.getMessage());
        }
        return "redirect:/vservers";
    }

    // =========================================================================
    // POST /vservers/{id}/unbind — Unbind a single backend service
    // =========================================================================

    @PostMapping("/{id}/unbind")
    public String unbind(
            @PathVariable Integer id,
            @RequestParam String serviceAddress,
            RedirectAttributes redirectAttrs) {

        try {
            virtualServerService.unbindService(id, serviceAddress.trim());
            redirectAttrs.addFlashAttribute("successMsg",
                    "Backend '" + serviceAddress + "' unbound successfully.");
        } catch (Exception e) {
            redirectAttrs.addFlashAttribute("errorMsg", "Failed to unbind: " + e.getMessage());
        }
        return "redirect:/vservers";
    }

    // =========================================================================
    // POST /vservers/{id}/delete — Delete vserver
    // =========================================================================

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Integer id, RedirectAttributes redirectAttrs) {
        try {
            VirtualServer vs = virtualServerService.getVirtualServerById(id);
            String name = vs.getVirtualServerName();
            virtualServerService.deleteVirtualServer(id);
            redirectAttrs.addFlashAttribute("successMsg", "VServer '" + name + "' deleted.");
        } catch (Exception e) {
            redirectAttrs.addFlashAttribute("errorMsg", "Failed to delete: " + e.getMessage());
        }
        return "redirect:/vservers";
    }
}