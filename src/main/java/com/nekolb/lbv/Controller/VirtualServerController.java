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
import java.util.Map;

@Controller
@RequestMapping("/vservers")
public class VirtualServerController {

    @Autowired
    private VirtualServerService virtualServerService;



    @GetMapping
    public String dashboard(Model model) {
        List<VirtualServer> vservers = virtualServerService.getAllVirtualServers();
        Map<String, Boolean> runningStatus = virtualServerService.getAllRunningStatus();


        long runningCount = vservers.stream()
                .filter(v -> runningStatus.getOrDefault(v.getVirtualServerName(), false))
                .count();

        long stoppedCount = vservers.size() - runningCount;

        long totalBackends = vservers.stream()
                .mapToLong(v -> v.getVirtualServerServices() != null
                        ? v.getVirtualServerServices().size() : 0)
                .sum();

        model.addAttribute("vservers", vservers);
        model.addAttribute("runningStatus", runningStatus);
        model.addAttribute("activeConns", virtualServerService.getActiveConnectionCounts());
        model.addAttribute("runningCount", runningCount);
        model.addAttribute("stoppedCount", stoppedCount);
        model.addAttribute("totalBackends", totalBackends);
        return "dashboard";
    }


    @GetMapping("/new")
    public String newForm(Model model) {
        VirtualServer vs = new VirtualServer();
        vs.setLbAlgorithm(LbAlgorithm.ROUND_ROBIN);
        model.addAttribute("vs", vs);
        model.addAttribute("algorithms", LbAlgorithm.values());
        return "vserver-form";
    }



    @PostMapping("/create")
    public String create(
            @RequestParam String virtualServerName,
            @RequestParam String virtualServerIP,
            @RequestParam Integer port,
            @RequestParam LbAlgorithm lbAlgorithm,
            @RequestParam(value = "virtualServerServices", required = false) List<String> services,
            RedirectAttributes redirectAttrs) {

        try {

            virtualServerService.addVirtualServer(virtualServerName, virtualServerIP, port);

            VirtualServer saved = virtualServerService.getAllVirtualServers()
                    .stream()
                    .filter(v -> v.getVirtualServerName().equals(virtualServerName))
                    .findFirst()
                    .orElseThrow();


            virtualServerService.updateVirtualServer(
                    saved.getId(), virtualServerName, virtualServerIP, port, lbAlgorithm);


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

            virtualServerService.updateVirtualServer(id, virtualServerName, virtualServerIP, port, lbAlgorithm);


            VirtualServer vs = virtualServerService.getVirtualServerById(id);
            List<String> existing = vs.getVirtualServerServices();

            if (existing != null) {
                for (String svc : List.copyOf(existing)) {
                    virtualServerService.unbindService(id, svc);
                }
            }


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