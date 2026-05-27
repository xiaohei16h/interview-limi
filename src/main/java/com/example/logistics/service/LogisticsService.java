package com.example.logistics.service;

import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.Label;
import com.example.logistics.dto.TrackNumber;
import com.example.logistics.exception.LogisticsException;

public interface LogisticsService {

    TrackNumber allocateTrackNumber(Long channelId) throws LogisticsException;

    Label allocateLabel(TrackNumber trackNumber) throws LogisticsException;

    CalcResult calcShipFee(CalcContext context);

    boolean checkAuth(String authJson);
}
