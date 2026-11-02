package ca.ubc.gdaay;
import java.util.Date;
import java.util.List;
import java.util.Map;
class SharedCalendarModel{
    public static Event addEvent(UserID uid, Course course, String name, Map<String,String> typeFields){
        // TODO: add event to SQL database
        return null;
    }
    public static Event updateEvent(UserID uid, EventID eid, Course course, String name, Map<String,String> typeFields){
        // TODO: update event in SQL database
        return null;
    }
    public static List<Event> returnFilteredEvents(Course[] courses, Date beforeDate, Date afterDate){
        // TODO: return list of filtered events
        return null;
    }
    public static Event deleteEvent(UserID uid, EventID eid){
        // TODO: return list of filtered events
        return null;
    }
    public static VoteRecord addVote(UserID uid, EventID eid, Vote vote){
        //TODO: add vote to event
        return null;
    }
}