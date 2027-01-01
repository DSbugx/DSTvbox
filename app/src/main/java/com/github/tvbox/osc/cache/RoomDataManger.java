package com.github.tvbox.osc.cache;

import android.text.TextUtils;

import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.bean.VodInfo;
import com.github.tvbox.osc.data.AppDataManager;
import com.google.gson.ExclusionStrategy;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.HistoryHelper;
import com.google.gson.FieldAttributes;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import com.orhanobut.hawk.Hawk;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * @author pj567
 * @date :2021/1/7
 * @description:
 */
public class RoomDataManger {
    static ExclusionStrategy vodInfoStrategy = new ExclusionStrategy() {
        @Override
        public boolean shouldSkipField(FieldAttributes field) {
            if (field.getDeclaringClass() == VodInfo.class && field.getName().equals("seriesFlags")) {
                return true;
            }
            if (field.getDeclaringClass() == VodInfo.class && field.getName().equals("seriesMap")) {
                return true;
            }
            return false;
        }

        @Override
        public boolean shouldSkipClass(Class<?> clazz) {
            return false;
        }
    };

    private static Gson getVodInfoGson() {
        return new GsonBuilder().addSerializationExclusionStrategy(vodInfoStrategy).create();
    }

    private static boolean isPoolClosedError(Throwable t) {
        while (t != null) {
            if (t instanceof IllegalStateException) {
                String msg = t.getMessage();
                if (msg != null) {
                    String lower = msg.toLowerCase(Locale.US);
                    if (lower.contains("connection pool") || lower.contains("closed")) {
                        return true;
                    }
                }
            }
            t = t.getCause();
        }
        return false;
    }

    public static void insertVodRecord(String sourceKey, VodInfo vodInfo) {
        try {
            insertVodRecordInternal(sourceKey, vodInfo);
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                insertVodRecordInternal(sourceKey, vodInfo);
            } else {
                throw e;
            }
        }
    }

    private static void insertVodRecordInternal(String sourceKey, VodInfo vodInfo) {
        VodRecordDao dao = AppDataManager.get().getVodRecordDao();
        if (Hawk.get(HawkConfig.HISTORY_MERGE, false)) {
            removeSameNameVodRecords(dao, sourceKey, vodInfo);
        }
        VodRecord record = dao.getVodRecord(sourceKey, vodInfo.id);
        if (record == null) {
            record = new VodRecord();
        }
        record.sourceKey = sourceKey;
        record.vodId = vodInfo.id;
        record.updateTime = System.currentTimeMillis();
        record.dataJson = getVodInfoGson().toJson(vodInfo);
        dao.insert(record);
    }

    public static VodInfo getVodInfo(String sourceKey, String vodId) {
        VodRecord record;
        try {
            record = AppDataManager.get().getVodRecordDao().getVodRecord(sourceKey, vodId);
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                record = AppDataManager.get().getVodRecordDao().getVodRecord(sourceKey, vodId);
            } else {
                throw e;
            }
        }
        try {
            if (record != null && record.dataJson != null && !TextUtils.isEmpty(record.dataJson)) {
                VodInfo vodInfo = getVodInfoGson().fromJson(record.dataJson, new TypeToken<VodInfo>() {
                }.getType());
                if (vodInfo.name == null)
                    return null;
                return vodInfo;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    public static void deleteVodRecord(String sourceKey, VodInfo vodInfo) {
        try {
            deleteVodRecordInternal(sourceKey, vodInfo);
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                deleteVodRecordInternal(sourceKey, vodInfo);
            } else {
                throw e;
            }
        }
    }

    private static void deleteVodRecordInternal(String sourceKey, VodInfo vodInfo) {
        VodRecordDao dao = AppDataManager.get().getVodRecordDao();
        VodRecord record = dao.getVodRecord(sourceKey, vodInfo.id);
        if (record != null) {
            dao.delete(record);
        }
    }

    public static List<VodInfo> getAllVodRecord(int limit) {
        try {
            return getAllVodRecordInternal(limit);
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                return getAllVodRecordInternal(limit);
            } else {
                throw e;
            }
        }
    }

    private static List<VodInfo> getAllVodRecordInternal(int limit) {
        VodRecordDao dao = AppDataManager.get().getVodRecordDao();
        Integer index = Hawk.get(HawkConfig.HISTORY_NUM, 0);
        Integer hisNum = HistoryHelper.getHisNum(index);
        List<VodRecord> recordList = dao.getAll(Integer.MAX_VALUE);
        List<VodInfo> vodInfoList = new ArrayList<>();
        boolean historyMerge = Hawk.get(HawkConfig.HISTORY_MERGE, false);
        Set<String> historyNames = historyMerge ? new HashSet<String>() : null;
        if (recordList != null) {
            for (VodRecord record : recordList) {
                VodInfo info = null;
                try {
                    if (record.dataJson != null && !TextUtils.isEmpty(record.dataJson)) {
                        info = getVodInfoGson().fromJson(record.dataJson, new TypeToken<VodInfo>() {
                        }.getType());
                        info.sourceKey = record.sourceKey;
                        info.updateTime = record.updateTime;
//                        SourceBean sourceBean = ApiConfig.get().getSource(info.sourceKey);
                        if (info.name == null)
                            info = null;
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
                String name = getVodRecordName(info);
                if (info != null) {
                    if (!historyMerge || TextUtils.isEmpty(name) || historyNames.add(name)) {
                        vodInfoList.add(info);
                    }
                }
            }
        }
        if (dao.getCount() > hisNum) {
            dao.reserver(hisNum);
        }
        int size = Math.min(vodInfoList.size(), Math.min(limit, hisNum));
        return new ArrayList<>(vodInfoList.subList(0, size));
    }

    private static void removeSameNameVodRecords(VodRecordDao dao, String sourceKey, VodInfo vodInfo) {
        String name = getVodRecordName(vodInfo);
        if (TextUtils.isEmpty(name)) return;
        for (VodRecord record : dao.getAll(Integer.MAX_VALUE)) {
            if (TextUtils.equals(sourceKey, record.sourceKey) && TextUtils.equals(vodInfo.id, record.vodId)) {
                continue;
            }
            try {
                VodInfo history = getVodInfoGson().fromJson(record.dataJson, new TypeToken<VodInfo>() {
                }.getType());
                if (TextUtils.equals(name, getVodRecordName(history))) {
                    dao.delete(record);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static String getVodRecordName(VodInfo vodInfo) {
        return vodInfo == null || vodInfo.name == null ? "" : vodInfo.name.trim();
    }

    public static void insertVodCollect(String sourceKey, VodInfo vodInfo) {
        try {
            insertVodCollectInternal(sourceKey, vodInfo);
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                insertVodCollectInternal(sourceKey, vodInfo);
            } else {
                throw e;
            }
        }
    }

    private static void insertVodCollectInternal(String sourceKey, VodInfo vodInfo) {
        VodCollectDao dao = AppDataManager.get().getVodCollectDao();
        VodCollect record = dao.getVodCollect(sourceKey, vodInfo.id);
        if (record != null) {
            return;
        }
        record = new VodCollect();
        record.sourceKey = sourceKey;
        record.vodId = vodInfo.id;
        record.updateTime = System.currentTimeMillis();
        record.name = vodInfo.name;
        record.pic = vodInfo.pic;
        dao.insert(record);
    }

    public static void deleteVodCollect(int id) {
        try {
            AppDataManager.get().getVodCollectDao().delete(id);
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                AppDataManager.get().getVodCollectDao().delete(id);
            } else {
                throw e;
            }
        }
    }

    public static void deleteVodCollect(String sourceKey, VodInfo vodInfo) {
        try {
            deleteVodCollectInternal(sourceKey, vodInfo);
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                deleteVodCollectInternal(sourceKey, vodInfo);
            } else {
                throw e;
            }
        }
    }

    private static void deleteVodCollectInternal(String sourceKey, VodInfo vodInfo) {
        VodCollectDao dao = AppDataManager.get().getVodCollectDao();
        VodCollect record = dao.getVodCollect(sourceKey, vodInfo.id);
        if (record != null) {
            dao.delete(record);
        }
    }

    public static void deleteVodCollectAll() {
        try {
            AppDataManager.get().getVodCollectDao().deleteAll();
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                AppDataManager.get().getVodCollectDao().deleteAll();
            } else {
                throw e;
            }
        }
    }

    public static void deleteVodRecordAll() {
        try {
            AppDataManager.get().getVodRecordDao().deleteAll();
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                AppDataManager.get().getVodRecordDao().deleteAll();
            } else {
                throw e;
            }
        }
    }

    public static boolean isVodCollect(String sourceKey, String vodId) {
        try {
            VodCollect record = AppDataManager.get().getVodCollectDao().getVodCollect(sourceKey, vodId);
            return record != null;
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                VodCollect record = AppDataManager.get().getVodCollectDao().getVodCollect(sourceKey, vodId);
                return record != null;
            } else {
                throw e;
            }
        }
    }

    public static List<VodCollect> getAllVodCollect() {
        try {
            return AppDataManager.get().getVodCollectDao().getAll();
        } catch (IllegalStateException e) {
            if (isPoolClosedError(e)) {
                AppDataManager.resetInstance();
                return AppDataManager.get().getVodCollectDao().getAll();
            } else {
                throw e;
            }
        }
    }
}
