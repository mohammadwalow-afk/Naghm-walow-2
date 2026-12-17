package com.walow.nagham;

/** أغنية واحدة. لا تعتمد على أندرويد حتى يمكن اختبارها. */
public class Song {
    public long id;
    public int no;
    public String file = "", nick = "", artistTag = "", artistOv = "";
    public boolean fav;
    public long dur;

    public String artist() {
        if (artistOv.length() > 0) return artistOv;
        if (artistTag.length() > 0) return artistTag;
        return Cmd.artistFromName(file);
    }

    public String title() {
        return nick.length() > 0 ? nick : Cmd.cleanName(file);
    }
}
