package com.yinhush.showerlite;

import org.json.JSONObject;

/** 设备条目。dtype=6 为淋浴，5 为水表，8 为直饮水，10 洗烘，20 吹风。 */
final class Device {
    final String id;
    String name;
    int dtype;
    boolean pinned;
    boolean running;
    int status = -1;
    long checkedAt, ownStart;
    int idleChecks;

    Device(String id, String name) {
        this.id = id;
        this.name = (name == null || name.isEmpty()) ? "设备 " + id : name;
    }

    boolean isShower() { return dtype == 6; }

    /** 798 设备类型：5 水表 / 6 淋浴 / 8 直饮水 / 10 洗烘 / 20 吹风。 */
    static String typeName(int dtype) {
        switch (dtype) {
            case 5: return "水表";
            case 6: return "淋浴";
            case 8: return "直饮水";
            case 10: return "洗烘";
            case 20: return "吹风";
            default: return "设备";
        }
    }

    String typeName() { return typeName(dtype); }

    /** 简单设备（水表/淋浴/直饮水）无运行模式，启动无需选项。 */
    static boolean simple(int dtype) { return dtype == 5 || dtype == 6 || dtype == 8; }

    JSONObject json() throws Exception {
        return new JSONObject()
                .put("id", id)
                .put("name", name)
                .put("dtype", dtype)
                .put("pinned", pinned)
                .put("ownStart", ownStart)
                .put("running", running);
    }

    static Device from(JSONObject o) {
        Device d = new Device(o.optString("id"), o.optString("name"));
        d.dtype = o.optInt("dtype", 0);
        d.pinned = o.optBoolean("pinned");
        d.ownStart = o.optLong("ownStart");
        d.running = o.optBoolean("running", d.ownStart > 0);
        d.checkedAt = o.optLong("checkedAt");
        d.status = o.optInt("status", -1);
        return d;
    }

    void acceptStatus(int value) { acceptStatus(value, false); }

    void acceptStatus(int value, boolean resumed) {
        status = value;
        checkedAt = System.currentTimeMillis();
        // 99 = 空闲；其它状态 = 正在出水/使用中
        if (value != 99) {
            running = true;
            idleChecks = 0;
        } else if (!running
                || ((resumed || ownStart > 0) && (ownStart == 0 || checkedAt - ownStart >= 7500))
                || ++idleChecks >= 5) {
            running = false;
            ownStart = 0;
            idleChecks = 0;
        }
    }
}
