package cz.inovatika.sdnnt.utils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Set;
import java.util.Stack;

public class VersionStringCast {

    public static JSONObject cast(JSONObject object) {
        Stack<JSONObject> stack = new Stack<>();
        stack.push(object);

        while(!stack.isEmpty()) {
            JSONObject popped = stack.pop();
            Set<String> keys = popped.keySet();

            new ArrayList<>(keys).forEach(key-> {
                Object o = popped.get(key);
                if (o instanceof JSONObject) {
                    stack.push((JSONObject)o);
                } else if (o instanceof JSONArray array) {
                    for (int i=0,ll=array.length();i<ll;i++) {
                        JSONObject jsonbj = array.optJSONObject(i);
                        if (jsonbj != null) {
                            stack.push(jsonbj);
                        }
                    }
                } else if (key.equals("_version_")) {
                    long version = popped.getLong("_version_");
                    popped.remove("_version_");
                    // cast to string
                    popped.put("version", ""+version);
                }

            });
        }
        return object;
    }

}
