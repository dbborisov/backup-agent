package com.backupagent.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.backupagent.domain.DailySequenceEntity;
import com.backupagent.domain.ProcedureEntity;
import com.backupagent.repository.DailySequenceRepository;

@Service
public class NamingService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyMMdd");
    private static final int DEFAULT_MAX = 36;
    private static final int EXTENDED_MAX = 1296; // 36^2

    private final DailySequenceRepository dailySequenceRepository;

    public NamingService(DailySequenceRepository dailySequenceRepository) {
        this.dailySequenceRepository = dailySequenceRepository;
    }

    @Transactional
    public String nextName(ProcedureEntity procedure, LocalDate today) {
        String yymmdd = DATE_FMT.format(today);
        DailySequenceEntity seq = dailySequenceRepository.findForUpdate(procedure.getPrefix(), yymmdd)
                .orElseGet(() -> createSequence(procedure.getPrefix(), yymmdd));

        int width = Math.max(procedure.getSeqWidth(), 1);
        int max = width == 1 ? DEFAULT_MAX : EXTENDED_MAX;
        int current = seq.getNextIndex();
        if (current >= max) {
            throw new IllegalStateException("Sequence overflow for prefix " + procedure.getPrefix() + " on " + yymmdd);
        }

        String seqStr = formatBase36(current, width);
        seq.setNextIndex(current + 1);
        dailySequenceRepository.save(seq);

        String prefix = procedure.getPrefix();
        String ext = procedure.getExt();
        String yearLastDigit = String.valueOf(today.getYear() % 10);
        String mm = String.format("%02d", today.getMonthValue());
        String dd = String.format("%02d", today.getDayOfMonth());

        return prefix + yearLastDigit + mm + dd + seqStr + "." + ext;
    }

    private DailySequenceEntity createSequence(String prefix, String yymmdd) {
        DailySequenceEntity seq = new DailySequenceEntity();
        seq.setPrefix(prefix);
        seq.setYymmdd(yymmdd);
        seq.setNextIndex(0);
        return dailySequenceRepository.save(seq);
    }

    private String formatBase36(int value, int width) {
        String digits = Integer.toString(value, 36).toUpperCase();
        if (digits.length() > width) {
            return digits;
        }
        return "0".repeat(Math.max(0, width - digits.length())) + digits;
    }
}
