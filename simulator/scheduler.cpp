#include <iostream>
#include <vector>
#include <algorithm>
using namespace std;

struct Process {
    int id;
    int arrival;
    int burst;
    int waiting;
    int turnaround;
    int remaining;
};

// ---------------- FCFS ----------------
void fcfs(vector<Process> p) {
    int n = p.size();
    int time = 0;

    sort(p.begin(), p.end(), [](Process a, Process b) {
        return a.arrival < b.arrival;
    });

    for (int i = 0; i < n; i++) {
        if (time < p[i].arrival)
            time = p[i].arrival;

        p[i].waiting = time - p[i].arrival;
        time += p[i].burst;
        p[i].turnaround = p[i].waiting + p[i].burst;
    }

    cout << "\n--- FCFS ---\n";
    double total_wt = 0, total_tat = 0;

    for (auto &x : p) {
        cout << "P" << x.id << " WT=" << x.waiting 
             << " TAT=" << x.turnaround << endl;
        total_wt += x.waiting;
        total_tat += x.turnaround;
    }

    cout << "Avg WT: " << total_wt / n << endl;
    cout << "Avg TAT: " << total_tat / n << endl;
}

// ---------------- SJF ----------------
void sjf(vector<Process> p) {
    int n = p.size();
    int time = 0, completed = 0;

    vector<bool> done(n, false);

    cout << "\n--- SJF (Non-Preemptive) ---\n";

    while (completed < n) {
        int idx = -1;
        int minBurst = 1e9;

        for (int i = 0; i < n; i++) {
            if (!done[i] && p[i].arrival <= time && p[i].burst < minBurst) {
                minBurst = p[i].burst;
                idx = i;
            }
        }

        if (idx == -1) {
            time++;
            continue;
        }

        p[idx].waiting = time - p[idx].arrival;
        time += p[idx].burst;
        p[idx].turnaround = p[idx].waiting + p[idx].burst;

        done[idx] = true;
        completed++;
    }

    double total_wt = 0, total_tat = 0;

    for (auto &x : p) {
        cout << "P" << x.id << " WT=" << x.waiting 
             << " TAT=" << x.turnaround << endl;
        total_wt += x.waiting;
        total_tat += x.turnaround;
    }

    cout << "Avg WT: " << total_wt / n << endl;
    cout << "Avg TAT: " << total_tat / n << endl;
}

// ---------------- Round Robin ----------------
void roundRobin(vector<Process> p, int quantum) {
    int n = p.size();
    int time = 0, completed = 0;

    for (int i = 0; i < n; i++)
        p[i].remaining = p[i].burst;

    cout << "\n--- Round Robin ---\n";

    while (completed < n) {
        bool progress = false;

        for (int i = 0; i < n; i++) {
            if (p[i].arrival <= time && p[i].remaining > 0) {
                progress = true;

                if (p[i].remaining > quantum) {
                    time += quantum;
                    p[i].remaining -= quantum;
                } else {
                    time += p[i].remaining;
                    p[i].waiting = time - p[i].arrival - p[i].burst;
                    p[i].turnaround = time - p[i].arrival;
                    p[i].remaining = 0;
                    completed++;
                }
            }
        }

        if (!progress)
            time++;
    }

    double total_wt = 0, total_tat = 0;

    for (auto &x : p) {
        cout << "P" << x.id << " WT=" << x.waiting 
             << " TAT=" << x.turnaround << endl;
        total_wt += x.waiting;
        total_tat += x.turnaround;
    }

    cout << "Avg WT: " << total_wt / n << endl;
    cout << "Avg TAT: " << total_tat / n << endl;
}

// ---------------- MAIN ----------------
int main() {
    int n;
    cout << "Enter number of processes: ";
    cin >> n;

    vector<Process> p(n);

    for (int i = 0; i < n; i++) {
        p[i].id = i + 1;
        cout << "Enter arrival and burst time for P" << i + 1 << ": ";
        cin >> p[i].arrival >> p[i].burst;
    }

    fcfs(p);
    sjf(p);

    int quantum;
    cout << "\nEnter time quantum for Round Robin: ";
    cin >> quantum;
    roundRobin(p, quantum);

    return 0;
}