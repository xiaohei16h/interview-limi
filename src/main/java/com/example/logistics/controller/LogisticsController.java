package com.example.logistics.controller;

import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.Label;
import com.example.logistics.dto.TrackNumber;
import com.example.logistics.service.LogisticsService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/rpc/logistics")
public class LogisticsController {

    private final LogisticsService logisticsService;

    public LogisticsController(LogisticsService logisticsService) {
        this.logisticsService = logisticsService;
    }

    @PostMapping("/allocateTrackNumber")
    public TrackNumber allocateTrackNumber(@RequestBody AllocateTrackNumberRequest req) {
        return logisticsService.allocateTrackNumber(req.channelId());
    }

    @PostMapping("/allocateLabel")
    public Label allocateLabel(@RequestBody TrackNumber trackNumber) {
        return logisticsService.allocateLabel(trackNumber);
    }

    @PostMapping("/calcShipFee")
    public CalcResult calcShipFee(@RequestBody CalcContext context) {
        return logisticsService.calcShipFee(context);
    }

    @PostMapping("/checkAuth")
    public Map<String, Boolean> checkAuth(@RequestBody CheckAuthRequest req) {
        return Map.of("result", logisticsService.checkAuth(req.authJson()));
    }

    public record AllocateTrackNumberRequest(Long channelId) {}

    public record CheckAuthRequest(String authJson) {}
}
