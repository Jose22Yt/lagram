package org.telegram.ui.lagram;

import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.MessagesController.DialogFilter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Arrays;

/** Display order only. Tab IDs remain indices in the controller's unmodified filter list. */
public final class CarbonFolders {
    public static String key(DialogFilter f) { return f.isDefault() ? "0" : String.valueOf(f.id); }

    public static ArrayList<Integer> visible(ArrayList<DialogFilter> filters, int account) {
        String[] saved = LagramConfig.carbonFolders(account).split("\\|",-1);
        HashSet<String> hidden = new HashSet<>();
        if (saved.length>1) hidden.addAll(Arrays.asList(saved[1].split(",")));
        if (LagramConfig.hideAllChatsFolder) hidden.add("0");
        HashMap<String,Integer> positions = new HashMap<>();
        int fallback = -1;
        for (int i=0;i<filters.size();i++) {
            DialogFilter f = filters.get(i);
            positions.put(key(f),i);
            if (!f.locked && fallback<0) fallback=i;
        }
        ArrayList<Integer> result = new ArrayList<>();
        for (String id : saved[0].split(",")) {
            Integer i = positions.remove(id);
            if (i!=null && !hidden.contains(id)) result.add(i);
        }
        for (int i=0;i<filters.size();i++) {
            String id = key(filters.get(i));
            if (positions.containsKey(id) && !hidden.contains(id)) result.add(i);
        }
        for (int i : result) if (!filters.get(i).locked) return result;
        if (fallback>=0) result.add(0,fallback);
        return result;
    }
}
